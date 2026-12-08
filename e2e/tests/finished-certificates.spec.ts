import { test, expect } from "@playwright/test";
import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { randomUUID } from "node:crypto";
import { call } from "../support/audit-api.mjs";
const fixture = JSON.parse(
  readFileSync(
    resolve(import.meta.dirname, "../test-results/fixture.json"),
    "utf8",
  ),
);
test.use({ trace: "off", screenshot: "off" });

test("institution attaches a finished PDF to the selected student and preserves the bytes", async ({
  page,
}) => {
  test.setTimeout(90_000);
  const suffix = randomUUID(),
    email = "attachment-" + suffix + "@example.test";
  const role = await call(
    "/api/access/roles",
    {
      name: "Adjuntos " + suffix,
      permissions: [
        "ORGANIZATION_VIEW",
        "ACADEMIC_VIEW",
        "CREDENTIAL_VIEW",
        "CREDENTIAL_CREATE",
        "STUDENT_VIEW",
        "TEMPLATE_MANAGE",
        "TEMPLATE_VIEW",
      ],
    },
    fixture.adminToken,
    "POST",
    201,
  );
  await call(
    "/api/access/users",
    {
      fullName: "Responsable ficticio de adjuntos",
      email,
      password: fixture.password,
      roleIds: [role.id],
    },
    fixture.adminToken,
    "POST",
    201,
  );
  await page.goto("/login");
  await page.getByLabel("Identificador de la organización").fill(fixture.slug);
  await page.getByLabel("Correo electrónico", { exact: true }).fill(email);
  await page.getByLabel("Contraseña", { exact: true }).fill(fixture.password);
  await page.getByRole("button", { name: "Ingresar", exact: true }).click();
  await expect(page).toHaveURL(/\/dashboard$/);
  try {
    const original = await page.evaluate(async (code) => {
      const s = JSON.parse(sessionStorage.getItem("credential_session")!);
      const headers = { Authorization: "Bearer " + s.token };
      const rows = await (await fetch("/api/credentials", { headers })).json();
      const credential = rows.find((c: any) => c.verificationCode === code);
      if (!credential) throw new Error("Fixture credential missing");
      const pdf = await fetch(
        "/api/credentials/" + credential.id + "/document",
        { headers },
      );
      if (!pdf.ok) throw new Error("Fixture PDF unavailable");
      return Array.from(new Uint8Array(await pdf.arrayBuffer()));
    }, fixture.verificationCode);
    await page.goto("/activities");
    await page
      .getByRole("button", { name: "Crear actividad", exact: true })
      .click();
    await page
      .getByLabel("Nombre de la actividad", { exact: true })
      .fill("Curso con PDF individual " + suffix);
    await page
      .getByRole("button", {
        name: "Guardar actividad y registrar estudiantes",
      })
      .click();
    await page.locator("input[type=checkbox]").first().check();
    await page
      .getByRole("button", { name: "Guardar estudiantes y continuar" })
      .click();
    await expect(page.getByRole("radio")).toHaveCount(2);
    await page
      .getByRole("radio", { name: /Adjuntar certificado por estudiante/ })
      .check();
    await expect(page.locator("app-certificate-assistant")).toHaveCount(0);
    const preparation = page.waitForResponse((r) =>
      /\/activities\/[^/]+\/drafts$/.test(new URL(r.url()).pathname),
    );
    await page
      .getByRole("button", {
        name: "Continuar para adjuntar certificados",
        exact: true,
      })
      .click();
    const draft = (await (await preparation).json())[0];
    expect(draft.deliveryMode).toBe("ATTACHED");
    await expect(
      page.getByRole("heading", {
        name: "Adjuntar un certificado por estudiante",
      }),
    ).toBeVisible();
    const upload = page.waitForResponse(
      (r) =>
        r.url().endsWith("/api/credentials/" + draft.id + "/document") &&
        r.request().method() === "POST",
    );
    await page
      .locator("input[type=file]")
      .setInputFiles({
        name: "certificado-individual.pdf",
        mimeType: "application/pdf",
        buffer: Buffer.from(original),
      });
    expect((await upload).status()).toBe(200);
    await expect(page.getByText("1 de 1 archivos guardados")).toBeVisible();
    await page.getByRole("button", { name: /Revisar PDF de/ }).click();
    await expect(page.getByRole("dialog")).toBeVisible();
    await page.getByRole("button", { name: "Cerrar PDF", exact: true }).click();
    const stored = await page.evaluate(async (id) => {
      const s = JSON.parse(sessionStorage.getItem("credential_session")!);
      const r = await fetch("/api/credentials/" + id + "/document", {
        headers: { Authorization: "Bearer " + s.token },
      });
      return Array.from(new Uint8Array(await r.arrayBuffer()));
    }, draft.id);
    expect(Buffer.from(stored)).toEqual(Buffer.from(original));
    await page
      .getByRole("link", { name: "Abrir documentos", exact: true })
      .click();
    await expect(
      page.getByRole("heading", {
        name: "Curso con PDF individual " + suffix,
        exact: true,
      }),
    ).toBeVisible();
    await expect(
      page.getByRole("button", { name: /^Generar PDF/ }),
    ).not.toBeVisible();
    expect(
      await page.evaluate(
        () => document.documentElement.scrollWidth <= innerWidth + 1,
      ),
    ).toBeTruthy();
  } finally {
    await page.evaluate(async () => {
      const s = JSON.parse(
        sessionStorage.getItem("credential_session") ?? "null",
      );
      if (s?.token)
        await fetch("/api/security/sessions/current", {
          method: "DELETE",
          headers: { Authorization: "Bearer " + s.token },
        });
      sessionStorage.removeItem("credential_session");
    });
  }
});
