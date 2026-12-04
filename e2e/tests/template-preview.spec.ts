import {test,expect} from '@playwright/test';
import {readFileSync} from 'node:fs';
import {resolve} from 'node:path';
import {randomUUID} from 'node:crypto';
import {call} from '../support/audit-api.mjs';

const fixture=JSON.parse(readFileSync(resolve(import.meta.dirname,'../test-results/fixture.json'),'utf8'));
test.use({trace:'off',screenshot:'off'});

test('institution previews editable certificate models without storing a version',async({page},info)=>{
  const suffix=randomUUID(),email='preview-'+suffix+'@example.test';
  const role=await call('/api/access/roles',{name:'Preview '+suffix,permissions:['ORGANIZATION_VIEW','TEMPLATE_VIEW','TEMPLATE_MANAGE']},fixture.adminToken,'POST',201);
  await call('/api/access/users',{fullName:'Responsable ficticio de plantillas',email,password:fixture.password,roleIds:[role.id]},fixture.adminToken,'POST',201);
  await page.goto('/login');await page.getByLabel('Identificador de la organización').fill(fixture.slug);await page.getByLabel('Correo electrónico',{exact:true}).fill(email);await page.getByLabel('Contraseña',{exact:true}).fill(fixture.password);await page.getByRole('button',{name:'Ingresar',exact:true}).click();await expect(page).toHaveURL(/\/dashboard$/);
  try{
    await page.goto('/organization/templates');await expect(page.getByRole('heading',{level:1,name:'Diseños de certificados'})).toBeVisible();
    const before=await page.evaluate(async()=>{const session=JSON.parse(sessionStorage.getItem('credential_session')!);const response=await fetch('/api/institution/templates',{headers:{Authorization:'Bearer '+session.token}});if(!response.ok)throw new Error('Template list unavailable');return (await response.json()).length;});
    await page.getByRole('button',{name:/^Crear diseño/}).click();
    const choices=info.project.name==='desktop'?['Certificado','Diploma','Título','Reconocimiento','Constancia']:['Certificado'];
    for(const choice of choices){
      await page.getByRole('group',{name:'Modelos de plantilla'}).getByRole('button',{name:choice,exact:true}).click();
      const response=page.waitForResponse(r=>r.url().endsWith('/api/institution/templates/preview')&&r.request().method()==='POST');await page.getByRole('button',{name:'Vista previa del borrador',exact:true}).click();
      const preview=await response;expect(preview.status()).toBe(200);expect(preview.headers()['cache-control']).toBe('no-store');const pdf=await preview.body();expect(pdf.subarray(0,5).toString()).toBe('%PDF-');
      await expect(page.getByRole('dialog')).toBeVisible();await expect(page.getByRole('button',{name:'Descargar muestra PDF'})).toBeVisible();
      expect(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+1)).toBeTruthy();
      if(info.project.name==='desktop')await info.attach('muestra-'+choice+'.pdf',{body:pdf,contentType:'application/pdf'});
      const download=page.waitForEvent('download');await page.getByRole('button',{name:'Descargar muestra PDF'}).click();expect((await download).suggestedFilename()).toBe('muestra-sin-validez.pdf');
      await page.getByRole('button',{name:'Cerrar muestra',exact:true}).click();await expect(page.getByRole('dialog')).not.toBeVisible();
    }
    const after=await page.evaluate(async()=>{const session=JSON.parse(sessionStorage.getItem('credential_session')!);return (await (await fetch('/api/institution/templates',{headers:{Authorization:'Bearer '+session.token}})).json()).length;});expect(after).toBe(before);
  }finally{await page.evaluate(async()=>{const session=JSON.parse(sessionStorage.getItem('credential_session')??'null');if(session?.token)await fetch('/api/security/sessions/current',{method:'DELETE',headers:{Authorization:'Bearer '+session.token}});sessionStorage.removeItem('credential_session');});}
});
