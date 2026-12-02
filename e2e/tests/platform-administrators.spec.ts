import {test,expect} from '@playwright/test';
import {readFileSync} from 'node:fs';
import {resolve} from 'node:path';

const fixture=JSON.parse(readFileSync(resolve(import.meta.dirname,'../test-results/fixture.json'),'utf8'));
test.use({trace:'off',screenshot:'off'});

test('global administrator can consult onboarding and readiness without silently enabling MFA',async({page,request})=>{
  await page.goto('/superadmin/login');
  await page.getByLabel('Correo electrónico',{exact:true}).fill(fixture.superEmail);
  await page.getByLabel('Contraseña',{exact:true}).fill(fixture.superPassword);
  await page.getByRole('button',{name:'Ingresar',exact:true}).click();
  await expect(page).toHaveURL(/\/superadmin\/organizations$/);
  try{
    await page.getByRole('button',{name:'Abrir menú lateral'}).click();
    await page.getByRole('link',{name:'Superadministradores',exact:true}).click();
    await expect(page.getByRole('heading',{level:1,name:'Superadministradores',exact:true})).toBeVisible();
    await expect(page.getByRole('link',{name:'activa MFA en tu cuenta',exact:true})).toBeVisible();
    await expect(page.getByRole('button',{name:'Crear invitación privada'})).toHaveCount(0);
    expect(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+1)).toBeTruthy();
    await page.getByRole('button',{name:'Abrir menú lateral'}).click();
    await page.getByRole('link',{name:'Preparación del sistema',exact:true}).click();
    await expect(page.getByRole('heading',{level:1,name:'Preparación del sistema',exact:true})).toBeVisible();
    await expect(page.getByText('El correo externo todavía no está activado.',{exact:false})).toBeVisible();
    expect((await request.get('/api/platform/operations/readiness')).status()).toBe(401);
    expect((await request.get('/api/platform/security/administrators')).status()).toBe(401);
    expect(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+1)).toBeTruthy();
  }finally{
    await page.evaluate(async()=>{const value=JSON.parse(sessionStorage.getItem('credential_session')??'null');if(value?.token)await fetch('/api/security/sessions/current',{method:'DELETE',headers:{Authorization:'Bearer '+value.token}});sessionStorage.removeItem('credential_session');});
  }
});

test('invitation activation does not accept a URL as a code or create a session on invalid proof',async({page})=>{
  await page.goto('/superadmin/login');await page.getByRole('link',{name:'Activar una invitación de superadministración'}).click();
  await expect(page).toHaveURL(/\/superadmin\/activate$/);
  await page.getByLabel('Código privado de activación').fill('https://example.com/private');
  await page.getByRole('button',{name:'Consultar invitación'}).click();
  await expect(page.getByRole('alert')).toContainText('formato del código');
  await page.getByLabel('Código privado de activación').fill('00000000-0000-4000-8000-000000000025.'+'A'.repeat(43));
  await page.getByRole('button',{name:'Consultar invitación'}).click();
  await expect(page.getByRole('alert')).toContainText('No se pudo validar la invitación');
  expect(await page.evaluate(()=>sessionStorage.getItem('credential_session'))).toBeNull();
  expect(page.url()).not.toContain('A'.repeat(43));
  expect(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+1)).toBeTruthy();
});
