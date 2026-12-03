import {test,expect} from '@playwright/test';
test('pilot guide exports participant observations without granting institutional approval',async({page})=>{
  await page.goto('/pilot/validation');await expect(page.getByRole('heading',{level:1,name:'Validación del piloto'})).toBeVisible();
  await expect(page.getByRole('status')).toContainText('0 de');
  await page.getByLabel('Resultado: Instalar y acceder',{exact:true}).selectOption('PASS');
  await page.getByLabel('Resultado: Nombre y logo institucionales',{exact:true}).selectOption('BLOCKED');
  const download=page.waitForEvent('download');await page.getByRole('button',{name:'Descargar informe',exact:true}).click();const file=await download;expect(file.suggestedFilename()).toMatch(/^validacion-piloto-.*\.json$/);
  const stream=await file.createReadStream();if(!stream)throw new Error('No report downloaded');const parts:Buffer[]=[];for await(const part of stream)parts.push(Buffer.from(part));const report=JSON.parse(Buffer.concat(parts).toString('utf8'));
  expect(report.source).toBe('USER_REPORTED');expect(report.institutionalAcceptance).toBe('NOT_RECORDED');expect(report.allCasesReportedPassed).toBe(false);expect(report.items.find((c:{id:string})=>c.id==='android-install').result).toBe('PASS');expect(report.items.find((c:{id:string})=>c.id==='pdf-brand').result).toBe('BLOCKED');expect(report.items.filter((c:{result:string})=>c.result==='PENDING').length).toBeGreaterThan(10);
  expect(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+1)).toBeTruthy();
});
