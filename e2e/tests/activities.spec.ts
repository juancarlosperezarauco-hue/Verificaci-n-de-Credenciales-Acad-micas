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
test("institution registers seminar students and generates generic certificates without models", async ({
  page,
}, info) => {
  test.setTimeout(90_000);
  const suffix = randomUUID(),
    email = "activity-" + suffix + "@example.test";
  const role = await call(
    "/api/access/roles",
    {
      name: "Actividad " + suffix,
      permissions: [
        "ORGANIZATION_VIEW",
        "ACADEMIC_VIEW",
        "CREDENTIAL_VIEW",
        "CREDENTIAL_CREATE",
        "CREDENTIAL_ISSUE",
        "STUDENT_VIEW",
        "TEMPLATE_VIEW",
        "TEMPLATE_MANAGE",
      ],
    },
    fixture.adminToken,
    "POST",
    201,
  );
  await call(
    "/api/access/users",
    {
      fullName: "Responsable ficticio de actividades",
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
    await page.goto("/activities");
    await page
      .getByRole("button", { name: "Crear actividad", exact: true })
      .click();
    await expect(page.locator(".start-guide,.workflow-steps")).toHaveCount(0);
    await page
      .getByLabel("Nombre de la actividad", { exact: true })
      .fill("Seminario ficticio " + suffix);
    await page
      .getByLabel("Tipo de actividad", { exact: true })
      .selectOption("Seminario");
    await page
      .getByLabel("Tipo de documento", { exact: true })
      .selectOption("RECONOCIMIENTO");
    await page
      .getByRole("button", {
        name: "Guardar actividad y registrar estudiantes",
      })
      .click();
    await page.locator("input[type=checkbox]").first().check();
    const enrollment = page.waitForResponse(
      (r) =>
        r.url().endsWith("/participants") && r.request().method() === "POST",
    );
    await page
      .getByRole("button", { name: "Guardar estudiantes y continuar" })
      .click();
    expect((await enrollment).status()).toBe(200);
    await expect(page.getByRole("radio")).toHaveCount(2);
    await expect(
      page.getByRole("radio", { name: /Generar certificado automáticamente/ }),
    ).toBeChecked();
    await expect(
      page.locator("app-certificate-assistant,input[type=file]"),
    ).toHaveCount(0);
    await page
      .getByText("Añadir duración, modalidad u otros datos", { exact: false })
      .click();
    await page
      .getByRole("button", { name: "Agregar dato adicional" })
      .first()
      .click();
    await page.getByLabel("Etiqueta", { exact: true }).fill("Duración");
    await page.getByLabel("Valor", { exact: true }).fill("40 horas");
    const preview = page.waitForResponse((r) =>
      /\/activities\/[^/]+\/preview$/.test(new URL(r.url()).pathname),
    );
    await page
      .getByRole("button", { name: "Vista previa PDF", exact: true })
      .first()
      .click();
    const response = await preview;
    expect(response.status()).toBe(200);
    const pdf = await response.body();
    expect(pdf.subarray(0, 5).toString()).toBe("%PDF-");
    await expect(page.getByRole("dialog")).toBeVisible();
    await page.getByRole("button", { name: "Cerrar", exact: true }).click();
    const prepared = page.waitForResponse((r) =>
      /\/activities\/[^/]+\/drafts$/.test(new URL(r.url()).pathname),
    );
    await page
      .getByRole("button", { name: "Preparar certificados automáticos" })
      .click();
    const drafts = await prepared;
    expect(drafts.status()).toBe(201);
    const documents = await drafts.json();
    expect(documents[0].status).toBe("DRAFT");
    expect(documents[0].credentialType).toBe("RECONOCIMIENTO");
    expect(documents[0].templateVersionId ?? null).toBeNull();
    expect(documents[0].additionalFields).toEqual([
      { label: "Duración", value: "40 horas" },
    ]);
    await expect(
      page.getByRole("heading", { name: "Prepara y emite tus certificados" }),
    ).toBeVisible();
    await expect(page.getByText("1 de 1 archivos guardados")).toBeVisible();
    await expect(
      page.getByRole("button", { name: /^Generar PDF de/ }),
    ).toHaveCount(0);
    await page.getByRole("button", { name: /^Revisar PDF de/ }).click();
    await expect(page.getByRole("dialog")).toBeVisible();
    await page.getByRole("button", { name: "Cerrar PDF", exact: true }).click();
    await page
      .getByRole("checkbox", { name: /^Confirmar revisión del certificado de/ })
      .check();
    const issue = page.waitForResponse(
      (r) =>
        r.url().endsWith("/api/credentials/" + documents[0].id + "/issue") &&
        r.request().method() === "PATCH",
    );
    await page.getByRole("button", { name: /^Emitir certificado de/ }).click();
    expect((await issue).status()).toBe(200);
    await expect(page.getByText("1 emitidos", { exact: true })).toBeVisible();
    await page
      .getByRole("link", { name: "Abrir documentos", exact: true })
      .click();
    await expect(
      page.getByRole("heading", {
        name: "Seminario ficticio " + suffix,
        exact: true,
      }),
    ).toBeVisible();
    expect(
      await page.evaluate(
        () => document.documentElement.scrollWidth <= innerWidth + 1,
      ),
    ).toBeTruthy();
    await info.attach("muestra-generica.pdf", {
      body: pdf,
      contentType: "application/pdf",
    });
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
