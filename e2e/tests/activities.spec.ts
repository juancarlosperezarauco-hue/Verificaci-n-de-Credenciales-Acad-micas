import {test,expect} from '@playwright/test';
import {readFileSync} from 'node:fs';
import {resolve} from 'node:path';
import {randomUUID} from 'node:crypto';
import {call} from '../support/audit-api.mjs';
const fixture=JSON.parse(readFileSync(resolve(import.meta.dirname,'../test-results/fixture.json'),'utf8'));
test.use({trace:'off',screenshot:'off'});
test('institution prepares an activity using an attached Word and optional recipient data',async({page},info)=>{
 test.setTimeout(90_000);
 const suffix=randomUUID(),email='activity-'+suffix+'@example.test';
 const role=await call('/api/access/roles',{name:'Actividad '+suffix,permissions:['ORGANIZATION_VIEW','ACADEMIC_VIEW','CREDENTIAL_VIEW','CREDENTIAL_CREATE','CREDENTIAL_ISSUE','STUDENT_VIEW','TEMPLATE_VIEW','TEMPLATE_MANAGE']},fixture.adminToken,'POST',201);
 await call('/api/access/users',{fullName:'Responsable ficticio de actividades',email,password:fixture.password,roleIds:[role.id]},fixture.adminToken,'POST',201);
 await page.goto('/login');await page.getByLabel('Identificador de la organización').fill(fixture.slug);await page.getByLabel('Correo electrónico',{exact:true}).fill(email);await page.getByLabel('Contraseña',{exact:true}).fill(fixture.password);await page.getByRole('button',{name:'Ingresar',exact:true}).click();await expect(page).toHaveURL(/\/dashboard$/);
 try{
  await page.goto('/activities');await page.getByRole('button',{name:'Crear actividad',exact:true}).click();
  await page.getByLabel('Nombre de la actividad',{exact:true}).fill('Taller ficticio '+suffix);await page.getByLabel('Tipo de actividad',{exact:true}).selectOption('Taller');await page.getByRole('button',{name:'Guardar actividad y continuar'}).click();
  await expect(page.getByRole('heading',{name:'¿Qué documento vas a entregar?'})).toBeVisible();await page.getByLabel('Tipo de documento',{exact:true}).selectOption('RECONOCIMIENTO');
  const sample=await page.evaluate(async()=>{const s=JSON.parse(sessionStorage.getItem('credential_session')!);const r=await fetch('/api/institution/templates/word/example',{headers:{Authorization:'Bearer '+s.token}});if(!r.ok)throw new Error('Word example unavailable');return Array.from(new Uint8Array(await r.arrayBuffer()));});
  await page.getByRole('radio',{name:/Subir un Word/}).check();
  const uploaded=page.waitForResponse(r=>r.url().endsWith('/api/institution/templates/word')&&r.request().method()==='POST');await page.locator('input[type=file]').setInputFiles({name:'modelo-ensayo.docx',mimeType:'application/vnd.openxmlformats-officedocument.wordprocessingml.document',buffer:Buffer.from(sample)});expect((await uploaded).status()).toBe(201);
  await page.getByText('Añadir duración, modalidad u otros datos',{exact:false}).click();await page.getByRole('button',{name:'Agregar dato adicional'}).click();await page.getByLabel('Etiqueta',{exact:true}).fill('Duración');await page.getByLabel('Valor',{exact:true}).fill('40 horas');
  await page.getByRole('button',{name:'Seleccionar estudiantes'}).click();await page.locator('input[type=checkbox]').first().check();await page.getByRole('button',{name:'Revisar documentos'}).click();
  const preview=page.waitForResponse(r=>/\/activities\/[^/]+\/preview$/.test(new URL(r.url()).pathname));await page.getByRole('button',{name:'Vista previa PDF',exact:true}).first().click();const response=await preview;expect(response.status()).toBe(200);const pdf=await response.body();expect(pdf.subarray(0,5).toString()).toBe('%PDF-');await expect(page.getByRole('dialog')).toBeVisible();await page.getByRole('button',{name:'Cerrar',exact:true}).click();
  const prepared=page.waitForResponse(r=>/\/activities\/[^/]+\/drafts$/.test(new URL(r.url()).pathname));await page.getByRole('button',{name:'Preparar 1 documentos'}).click();const drafts=await prepared;expect(drafts.status()).toBe(201);const documents=await drafts.json();expect(documents[0].status).toBe('DRAFT');expect(documents[0].credentialType).toBe('RECONOCIMIENTO');expect(documents[0].additionalFields).toEqual([{label:'Duración',value:'40 horas'}]);
  await expect(page.getByRole('heading',{name:'Prepara y emite tus certificados'})).toBeVisible();const generation=page.waitForResponse(r=>r.url().endsWith('/api/credentials/'+documents[0].id+'/generate-document'));await page.getByRole('button',{name:/^Generar PDF de/}).click();expect((await generation).status()).toBe(200);
  await page.getByRole('button',{name:/^Revisar PDF de/}).click();await expect(page.getByRole('dialog')).toBeVisible();await page.getByRole('button',{name:'Cerrar PDF',exact:true}).click();await page.getByRole('checkbox',{name:/^Confirmar revisión del certificado de/}).check();
  const issue=page.waitForResponse(r=>r.url().endsWith('/api/credentials/'+documents[0].id+'/issue')&&r.request().method()==='PATCH');await page.getByRole('button',{name:/^Emitir certificado de/}).click();expect((await issue).status()).toBe(200);await expect(page.getByText('1 emitidos',{exact:true})).toBeVisible();
  await page.getByRole('link',{name:'Abrir documentos',exact:true}).click();await expect(page.getByRole('heading',{name:'Taller ficticio '+suffix,exact:true})).toBeVisible();expect(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+1)).toBeTruthy();
  await info.attach('muestra-word.pdf',{body:pdf,contentType:'application/pdf'});
 }finally{await page.evaluate(async()=>{const s=JSON.parse(sessionStorage.getItem('credential_session')??'null');if(s?.token)await fetch('/api/security/sessions/current',{method:'DELETE',headers:{Authorization:'Bearer '+s.token}});sessionStorage.removeItem('credential_session');});}
});
