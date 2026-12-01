import {test,expect} from '@playwright/test';
import {createHmac,randomUUID} from 'node:crypto';
import {readFileSync} from 'node:fs';
import {resolve} from 'node:path';
import {call,organizationProfile} from '../support/audit-api.mjs';

const fixture=JSON.parse(readFileSync(resolve(import.meta.dirname,'../test-results/fixture.json'),'utf8'));
test.use({trace:'off',screenshot:'off'});
function otp(secret:string){
  const alphabet='ABCDEFGHIJKLMNOPQRSTUVWXYZ234567';let bits=0,buffer=0;const bytes:number[]=[];
  for(const char of secret){buffer=(buffer<<5)|alphabet.indexOf(char);bits+=5;if(bits>=8){bits-=8;bytes.push((buffer>>bits)&255);}}
  const counter=Buffer.alloc(8);counter.writeBigUInt64BE(BigInt(Math.floor(Date.now()/30000)));
  const digest=createHmac('sha1',Buffer.from(bytes)).update(counter).digest(),offset=digest[19]&15;
  return ((digest.readUInt32BE(offset)&0x7fffffff)%1000000).toString().padStart(6,'0');
}

test('lost-factor request stays unauthenticated, is visible to platform and cancellation preserves old MFA',async({page})=>{
  test.setTimeout(90_000);
  const suffix=randomUUID(),password='MfaAcceptance!'+randomUUID(),slug='mfarecovery-'+suffix,email='mfarecovery-'+suffix+'@example.test';
  const platform=await call('/api/auth/platform/login',{email:fixture.superEmail,password:fixture.superPassword});
  let active:string|null=null;
  try{
    const registered=await call('/api/auth/organizations/register',{organizationSlug:slug,password,profile:organizationProfile('Instituto ficticio de recuperación MFA',email,suffix)},null,'POST',201);
    await call('/api/platform/organizations/'+registered.tenantId+'/status',{status:'ACTIVE',reason:'Prueba ficticia de recuperación MFA'},platform.token,'PATCH');
    const owner=await call('/api/auth/login',{organizationSlug:slug,email,password});
    const prepared=await call('/api/security/mfa/setup',{password},owner.token);
    const enabled=await call('/api/security/mfa/confirm',{code:otp(prepared.secret)},owner.token);active=enabled.session.token;
    await page.goto('/login');
    await page.getByLabel('Identificador de la organización').fill(slug);
    await page.getByLabel('Correo electrónico',{exact:true}).fill(email);
    await page.getByLabel('Contraseña',{exact:true}).fill(password);
    await page.getByRole('button',{name:'Ingresar',exact:true}).click();
    await expect(page.getByRole('heading',{name:'Confirma tu acceso'})).toBeVisible();
    await page.getByRole('button',{name:'Perdí mi autenticador y mis códigos',exact:true}).click();
    await expect(page).toHaveURL(/\/mfa\/recovery$/);
    await expect(page.getByRole('status')).toContainText('0 de 2 aprobaciones válidas');
    expect(await page.evaluate(()=>sessionStorage.getItem('credential_session'))).toBeNull();
    const privateCode=await page.evaluate(()=>sessionStorage.getItem('credential_mfa_recovery'));
    expect(privateCode).toMatch(/^[0-9a-f-]{36}\.[A-Za-z0-9_-]{43}$/);
    const [id,token]=privateCode!.split('.');expect(page.url()).not.toContain(token);
    await page.reload();await expect(page.getByRole('status')).toContainText('En revisión');
    await call('/api/auth/mfa/account-recovery/setup',{id,recoveryToken:token,password},null,'POST',401);
    await page.locator('summary').filter({hasText:'Cancelar esta recuperación'}).click();
    await page.getByLabel('Contraseña actual',{exact:true}).fill(password);
    await page.getByRole('button',{name:'Confirmar cancelación',exact:true}).click();
    await expect(page.getByRole('status')).toContainText('Cancelada');
    expect(await page.evaluate(()=>sessionStorage.getItem('credential_mfa_recovery'))).toBeNull();
    const state=await call('/api/auth/mfa/account-recovery/status',{id,recoveryToken:token});expect(state.status).toBe('CANCELLED');
    await page.goto('/login');await page.getByLabel('Identificador de la organización').fill(slug);await page.getByLabel('Correo electrónico',{exact:true}).fill(email);await page.getByLabel('Contraseña',{exact:true}).fill(password);await page.getByRole('button',{name:'Ingresar',exact:true}).click();
    await page.getByLabel('Código de autenticación o recuperación').fill(enabled.recoveryCodes[0]);await page.getByRole('button',{name:'Verificar y entrar',exact:true}).click();await expect(page).toHaveURL(/\/dashboard$/);
    const final=JSON.parse((await page.evaluate(()=>sessionStorage.getItem('credential_session')))!);await call('/api/security/sessions/current',null,final.token,'DELETE',204);
    await page.evaluate(session=>sessionStorage.setItem('credential_session',JSON.stringify(session)),platform);
    await page.goto('/superadmin/mfa-recovery');await expect(page.getByRole('heading',{name:'Recuperación de accesos',exact:true})).toBeVisible();
    const article=page.locator('article').filter({hasText:id});await expect(article).toContainText(email);await expect(article.getByText('Cancelada',{exact:true})).toBeVisible();await expect(article.getByRole('button',{name:'Revisar identidad y decidir'})).toHaveCount(0);
    expect(await page.evaluate(()=>document.documentElement.scrollWidth<=window.innerWidth+1)).toBeTruthy();
  }finally{
    if(active)await call('/api/security/sessions/current',null,active,'DELETE',204);
    await call('/api/security/sessions/current',null,platform.token,'DELETE',204);
  }
});
