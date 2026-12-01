import { test, expect } from '@playwright/test';
import { randomUUID } from 'node:crypto';
import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { call, organizationProfile } from '../support/audit-api.mjs';

const fixture=JSON.parse(readFileSync(resolve(import.meta.dirname,'../test-results/fixture.json'),'utf8'));
test.use({trace:'off',screenshot:'off'});

test('institution chooses requested colors, previews styles, saves and keeps other tenants unchanged',async({page},info)=>{
  test.setTimeout(90_000);
  const password='Style!'+randomUUID();
  const platform=await call('/api/auth/platform/login',{email:fixture.superEmail,password:fixture.superPassword});
  async function institution(){
    const suffix=randomUUID(),slug='style-'+suffix,email='style-'+suffix+'@example.test';
    const registered=await call('/api/auth/organizations/register',{
      organizationSlug:slug,password,profile:organizationProfile('Instituto ficticio de diseño',email,suffix),
    },null,'POST',201);
    await call('/api/platform/organizations/'+registered.tenantId+'/status',{
      status:'ACTIVE',reason:'Prueba ficticia de identidad visual',
    },platform.token,'PATCH');
    return {session:await call('/api/auth/login',{organizationSlug:slug,email,password}),slug,email};
  }
  const first=await institution(),other=await institution();
  const original=await call('/api/institution/profile',null,other.session.token,'GET');
  await page.goto('/login');
  await page.getByLabel('Identificador de la organización').fill(first.slug);
  await page.getByLabel('Correo electrónico',{exact:true}).fill(first.email);
  await page.getByLabel('Contraseña',{exact:true}).fill(password);
  await page.getByRole('button',{name:'Ingresar',exact:true}).click();
  await expect(page).toHaveURL(/\/dashboard$/);
  await page.goto('/institution');
  await expect(page.getByRole('heading',{name:'Una identidad con tus colores'})).toBeVisible();
  await page.getByLabel('¿Qué colores quieres para tu institución?').fill('Azul marino, blanco y dorado, clásico');
  await page.getByRole('button',{name:'Sugerir estilos',exact:true}).click();
  await expect(page.locator('.suggestion')).toHaveCount(3);
  await page.locator('.suggestion').filter({has:page.getByText('Clásico',{exact:true})}).click();
  await expect(page.locator('#primary-hex')).toHaveValue('#17365D');
  await expect(page.locator('#secondary-hex')).toHaveValue('#FFFFFF');
  await expect(page.locator('#accent-hex')).toHaveValue('#D4A72C');
  await expect(page.locator('.preview')).toHaveAttribute('data-style','CLASICO');
  await page.getByRole('button',{name:'Certificado',exact:true}).click();
  await expect(page.getByText('Ejemplo visual · Sin validez académica')).toBeVisible();
  await page.getByRole('button',{name:'Guardar identidad visual',exact:true}).click();
  await expect(page.getByText('Identidad visual actualizada.')).toBeVisible();
  await expect(page.locator('html')).toHaveAttribute('data-institution-theme','clasico');
  await page.reload();
  await expect(page.locator('#primary-hex')).toHaveValue('#17365D');
  await expect(page.locator('html')).toHaveAttribute('data-institution-theme','clasico');
  const saved=await call('/api/institution/profile',null,first.session.token,'GET');
  expect(saved.primaryColor).toBe('#17365D');expect(saved.brandingStyle).toBe('CLASICO');
  expect(await call('/api/institution/profile',null,other.session.token,'GET')).toEqual(original);
  await page.getByLabel('¿Qué colores quieres para tu institución?').fill('no reconozco este color');
  await page.getByRole('button',{name:'Sugerir estilos',exact:true}).click();
  await expect(page.getByRole('alert')).toContainText('Indica colores');
  expect(await page.evaluate(()=>document.documentElement.scrollWidth<=window.innerWidth)).toBeTruthy();
  // Store only non-private preview imagery, without account headers, tokens or credentials.
  await page.locator('app-branding-studio').screenshot({path:resolve(import.meta.dirname,
    '../test-results/artifacts/branding-studio-'+info.project.name+'.png')});
  for(const session of [first.session,other.session,platform])
    await call('/api/security/sessions/current',null,session.token,'DELETE',204);
});
