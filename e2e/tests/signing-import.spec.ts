import { test, expect } from '@playwright/test';
import { randomUUID } from 'node:crypto';
import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { call, organizationProfile, verifyEmail, base } from '../support/audit-api.mjs';
import { testSigner } from '../support/test-signer.mjs';

const fixture = JSON.parse(readFileSync(resolve(import.meta.dirname, '../test-results/fixture.json'), 'utf8'));
test.use({ trace: 'off', screenshot: 'off' });

test('presentation: imported PFX signs an activity diploma, student downloads it and guests reject alterations', async ({ page, request }, info) => {
  test.setTimeout(150_000);
  const suffix = randomUUID(), password = 'Presentation!' + randomUUID();
  const email = 'pfx-admin-' + suffix + '@example.test', slug = 'pfx-' + suffix;
  // Reuse the isolated bootstrap session rather than spending the global login budget per viewport.
  const platform = { token: fixture.platformToken };
  expect(platform.token).toBeTruthy();
  const org = await call('/api/auth/organizations/register', {
    organizationSlug: slug, password,
    profile: organizationProfile('Institución FICTICIA de presentación', email, suffix),
  }, null, 'POST', 201);
  await call('/api/platform/organizations/' + org.tenantId + '/status', {
    status: 'ACTIVE', reason: 'Ensayo automatizado ficticio de importación PFX',
  }, platform.token, 'PATCH');
  const admin = await call('/api/auth/login', { organizationSlug: slug, email, password });
  const studentEmail = 'pfx-student-' + suffix + '@example.test';
  const student = await call('/api/auth/student/register', { email: studentEmail, password }, null, 'POST', 201);
  const profile = await call('/api/me/profile', {
    fullName: 'Estudiante FICTICIO de presentación', country: 'BO', documentType: 'CI',
    documentNumber: suffix, dateOfBirth: '2001-03-15', department: 'Santa Cruz',
  }, student.token, 'PATCH');
  await verifyEmail(studentEmail);
  await call('/api/students/redeem', { code: profile.searchCode }, admin.token);
  try {
    await page.goto('/login');
    await page.getByLabel('Identificador de la organización').fill(slug);
    await page.getByLabel('Correo electrónico', { exact: true }).fill(email);
    await page.getByLabel('Contraseña', { exact: true }).fill(password);
    await page.getByRole('button', { name: 'Ingresar', exact: true }).click();
    await expect(page).toHaveURL(/\/dashboard$/);
    await page.goto('/organization/signing');
    const signer = await testSigner();
    const upload = { name: 'presentation-test.pfx', mimeType: 'application/x-pkcs12', buffer: signer.buffer };
    const file = page.getByLabel('Archivo PKCS12 (.p12 o .pfx)', { exact: true });
    const secret = page.getByLabel('Contraseña del archivo', { exact: true });
    await file.setInputFiles(upload);
    await secret.fill('wrong-test-password');
    await page.getByRole('button', { name: 'Importar y proteger certificado' }).click();
    await expect(page.getByRole('alert')).toContainText('No se pudo abrir el PKCS12');
    await expect(secret).toHaveValue('');
    await expect(file).toHaveValue('');
    expect((await call('/api/institution/signing-key', null, admin.token, 'GET')).configured).toBe(false);
    await file.setInputFiles(upload);
    await secret.fill(signer.password);
    await page.getByRole('checkbox', { name: 'Exigir firma digital antes de emitir documentos nuevos.' }).check();
    await page.getByRole('button', { name: 'Importar y proteger certificado' }).click();
    await expect(page.getByRole('status')).toContainText('Certificado importado');
    await expect(secret).toHaveValue('');
    const configured = await call('/api/institution/signing-key', null, admin.token, 'GET');
    expect(configured.configured).toBe(true); expect(configured.testOnly).toBe(true); expect(configured.required).toBe(true);

    await page.goto('/activities');
    await page.getByRole('button', { name: 'Crear actividad', exact: true }).click();
    await page.getByLabel('Nombre de la actividad', { exact: true }).fill('Taller FICTICIO de presentación ' + suffix);
    await page.getByLabel('Tipo de actividad', { exact: true }).selectOption('Taller');
    await page.getByLabel('Tipo de documento', { exact: true }).selectOption('DIPLOMA');
    await page.getByRole('button', { name: 'Guardar actividad y registrar estudiantes' }).click();
    await page.locator('input[type=checkbox]').first().check();
    await page.getByRole('button', { name: 'Guardar estudiantes y continuar' }).click();
    await expect(page.getByRole('radio')).toHaveCount(2);
    const prepared = page.waitForResponse(r => /\/activities\/[^/]+\/drafts$/.test(new URL(r.url()).pathname));
    await page.getByRole('button', { name: 'Preparar certificados automáticos' }).click();
    const drafts = await (await prepared).json(), credential = drafts[0];
    await call('/api/credentials/' + credential.id + '/issue', {}, admin.token, 'PATCH', 400);
    page.once('dialog', dialog => dialog.accept());
    const signed = page.waitForResponse(r => r.url().endsWith('/api/credentials/' + credential.id + '/sign'));
    await page.getByRole('button', { name: 'Firmar PDF', exact: true }).click();
    expect((await signed).status()).toBe(200);
    await page.getByRole('button', { name: /^Revisar PDF de/ }).click();
    await expect(page.getByRole('dialog')).toBeVisible();
    await page.getByRole('button', { name: 'Cerrar PDF', exact: true }).click();
    await page.getByRole('checkbox', { name: /^Confirmar revisión del certificado de/ }).check();
    const emitted = page.waitForResponse(r => r.url().endsWith('/api/credentials/' + credential.id + '/issue') && r.request().method() === 'PATCH');
    await page.getByRole('button', { name: /^Emitir certificado de/ }).click();
    const issuedResponse = await emitted;
    expect(issuedResponse.status()).toBe(200);
    const issued = await issuedResponse.json();
    const pdf = await request.get(base + '/api/me/credentials/' + issued.id + '/document', { headers: { Authorization: 'Bearer ' + student.token } });
    expect(pdf.status()).toBe(200);
    const bytes = await pdf.body(); expect(bytes.subarray(0, 5).toString()).toBe('%PDF-');
    await page.goto('/verify/' + issued.verificationCode);
    await expect(page.getByText('Emitida en la plataforma', { exact: true })).toBeVisible();
    const pdfInput = page.getByLabel('Comparar el PDF recibido');
    await pdfInput.setInputFiles({ name: 'diploma-ficticio.pdf', mimeType: 'application/pdf', buffer: bytes });
    await expect(page.getByText('Firma criptográfica íntegra y firmante coincidente', { exact: true })).toBeVisible();
    await expect(page.getByText('Certificado de PRUEBA.', { exact: false })).toBeVisible();
    await pdfInput.setInputFiles({ name: 'diploma-alterado.pdf', mimeType: 'application/pdf', buffer: Buffer.concat([bytes, Buffer.from('\n% altered test\n')]) });
    await expect(page.getByText('El archivo NO coincide con el PDF registrado', { exact: true })).toBeVisible();
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth + 1)).toBeTruthy();
    await page.getByLabel('Código de verificación', { exact: true }).fill('invalid');
    await expect(page.locator('article')).toHaveCount(0);
    await info.attach('presentation-result', { contentType: 'application/json', body: Buffer.from(JSON.stringify({ fictional: true, pfxImported: true, wrongPasswordRejected: true, signatureRequired: true, signedDiplomaIssued: true, studentDownload: true, originalVerified: true, alteredRejected: true, staleResultCleared: true })) });
  } finally {
    await page.evaluate(async () => {
      const session = JSON.parse(sessionStorage.getItem('credential_session') ?? 'null');
      if (session?.token) await fetch('/api/security/sessions/current', { method: 'DELETE', headers: { Authorization: 'Bearer ' + session.token } });
      sessionStorage.removeItem('credential_session');
    });
    for (const account of [admin, student]) await call('/api/security/sessions/current', null, account.token, 'DELETE', 204);
  }
});
