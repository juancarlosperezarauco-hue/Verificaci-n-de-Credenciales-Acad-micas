import {test,expect} from '@playwright/test';
import {randomUUID} from 'node:crypto';
import {readFileSync} from 'node:fs';
import {resolve} from 'node:path';
import {call,verifyEmail,base} from '../support/audit-api.mjs';

const fixture=JSON.parse(readFileSync(resolve(import.meta.dirname,'../test-results/fixture.json'),'utf8'));
test.use({trace:'off',screenshot:'off'});
test('student shares selected diplomas by QR and revokes guest viewing and downloads',async({page,browser,request})=>{
  test.setTimeout(120_000);
  const admin=await call('/api/auth/login',{organizationSlug:fixture.slug,email:fixture.adminEmail,password:fixture.password});
  const email='sharing-'+randomUUID()+'@example.test',password='Sharing!'+randomUUID();
  const student=await call('/api/auth/student/register',{email,password},null,'POST',201);
  const profile=await call('/api/me/profile',{fullName:'Titular Ficticio QR',country:'BO',documentType:'CI',documentNumber:randomUUID(),dateOfBirth:'2001-01-01',department:'Santa Cruz'},student.token,'PATCH');
  await verifyEmail(email);await call('/api/students/redeem',{code:profile.searchCode},admin.token);
  async function issue(title:string){const draft=await call('/api/credentials',{studentId:profile.id,credentialType:'DIPLOMA',title},admin.token,'POST',201);await call('/api/credentials/'+draft.id+'/generate-document',{},admin.token);return call('/api/credentials/'+draft.id+'/issue',{},admin.token,'PATCH');}
  const first=await issue('Diploma seleccionado A'),second=await issue('Diploma seleccionado B'),hidden=await issue('Diploma privado C');
  const guest=await browser.newContext({viewport:page.viewportSize()??{width:1440,height:1000}});
  let shareId='';
  try{
    await page.goto('/student/login');await page.getByLabel('Correo electrónico',{exact:true}).fill(email);await page.getByLabel('Contraseña',{exact:true}).fill(password);await page.getByRole('button',{name:'Ingresar',exact:true}).click();await expect(page).toHaveURL(/\/student\/account$/);
    await page.goto('/student/share');await expect(page.getByRole('heading',{level:1,name:'Compartir mis credenciales'})).toBeVisible();
    await page.getByRole('checkbox',{name:/Diploma seleccionado A/}).check();await page.getByRole('checkbox',{name:/Diploma seleccionado B/}).check();await page.getByRole('button',{name:'Continuar con estos documentos'}).click();
    await page.getByLabel('Nombre para reconocer esta selección').fill('Selección ficticia E2E');
    const created=page.waitForResponse(r=>r.url().endsWith('/api/me/credential-shares')&&r.request().method()==='POST');await page.getByRole('button',{name:'Generar QR de esta selección'}).click();const createdResponse=await created;expect(createdResponse.status()).toBe(201);shareId=(await createdResponse.json()).id;
    await expect(page.getByRole('img',{name:'QR para verificar los documentos seleccionados'})).toBeVisible();
    const link=await page.getByLabel('Enlace para compartir',{exact:true}).inputValue();const parsed=new URL(link);expect(parsed.pathname).toBe('/shared-credentials');expect(parsed.search).toBe('');expect(new URLSearchParams(parsed.hash.slice(1)).get('token')?.length).toBe(43);
    const publicPage=await guest.newPage();const publicResponse=publicPage.waitForResponse(r=>r.url().endsWith('/api/public/credential-shares/view'));
    await publicPage.goto(link);const response=await publicResponse;expect(response.status()).toBe(200);expect(response.headers()['cache-control']).toBe('no-store');expect(response.request().headers()['authorization']).toBeUndefined();
    await expect(publicPage.getByRole('heading',{name:'Diploma seleccionado A',exact:true})).toBeVisible();await expect(publicPage.getByRole('heading',{name:'Diploma seleccionado B',exact:true})).toBeVisible();await expect(publicPage.getByText('Diploma privado C',{exact:true})).toHaveCount(0);await expect(publicPage.getByText(profile.documentNumber,{exact:false})).toHaveCount(0);
    expect(await publicPage.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+1)).toBeTruthy();
    const body=await response.json();expect(body.items.length).toBe(2);expect(body.items.every((item:any)=>!('documentNumber'in item)&&!('studentId'in item)&&!('email'in item)&&!('replacedByCode'in item))).toBeTruthy();
    const card=publicPage.getByRole('article',{name:'Diploma seleccionado A',exact:true});const download=publicPage.waitForEvent('download');await card.getByRole('button',{name:'Descargar PDF original'}).click();expect((await download).suggestedFilename()).toMatch(/\.pdf$/);
    const pdf=await request.get(base+'/api/me/credentials/'+first.id+'/document',{headers:{Authorization:'Bearer '+student.token}});expect(pdf.status()).toBe(200);
    await card.getByLabel('Comprobar el PDF que recibiste').setInputFiles({name:'recibido.pdf',mimeType:'application/pdf',buffer:await pdf.body()});await expect(card.getByText('El archivo coincide exactamente con el PDF registrado.')).toBeVisible();
    const proof=new URLSearchParams(parsed.hash.slice(1)).get('token');const forbidden=await request.post(base+'/api/public/credential-shares/documents/'+hidden.id,{data:{token:proof}});expect(forbidden.status()).toBe(404);
    await issue('Nuevo documento que no debe añadirse');await publicPage.getByRole('button',{name:'Actualizar estados'}).click();await expect(publicPage.getByText('2 documentos compartidos',{exact:true})).toBeVisible();await expect(publicPage.getByText('Nuevo documento que no debe añadirse',{exact:true})).toHaveCount(0);
    await page.getByRole('button',{name:'Dejar de compartir',exact:true}).click();await page.getByRole('button',{name:'Confirmar',exact:true}).click();await expect(page.getByRole('status')).toContainText('Dejaste de compartir');
    await publicPage.reload();await expect(publicPage.getByRole('alert')).toContainText('no está disponible');await expect(publicPage.getByRole('heading',{name:'Diploma seleccionado A',exact:true})).toHaveCount(0);
    const denied=await request.post(base+'/api/public/credential-shares/documents/'+second.id,{data:{token:proof}});expect(denied.status()).toBe(404);
  }finally{
    if(shareId)await call('/api/me/credential-shares/'+shareId,null,student.token,'DELETE',204);
    await guest.close();
    await page.evaluate(async()=>{const session=JSON.parse(sessionStorage.getItem('credential_session')??'null');if(session?.token)await fetch('/api/security/sessions/current',{method:'DELETE',headers:{Authorization:'Bearer '+session.token}});sessionStorage.removeItem('credential_session');});
    await call('/api/security/sessions/current',null,admin.token,'DELETE',204);await call('/api/security/sessions/current',null,student.token,'DELETE',204);
  }
});
