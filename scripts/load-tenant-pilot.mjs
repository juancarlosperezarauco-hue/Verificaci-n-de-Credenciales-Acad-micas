// A paced, isolated pilot. This cannot target AWS, an arbitrary URL or the main DB.
import {parseArgs} from 'node:util';
import {execFileSync} from 'node:child_process';
import {readFileSync,writeFileSync} from 'node:fs';
import {resolve} from 'node:path';
import {randomUUID,randomBytes} from 'node:crypto';
import {performance} from 'node:perf_hooks';
import {setTimeout as pause} from 'node:timers/promises';
import {base,call,organizationProfile,verifyEmail} from '../e2e/support/audit-api.mjs';
import {durationSeconds,exactIds,validPage,validPdf,summarizeSamples} from './lib/pilot-load.mjs';

if(process.env.E2E_ALLOW_FIXTURES!=='isolated-audit'||base!=='http://127.0.0.1:4301')
  throw new Error('Solo se admite el entorno audit aislado.');
const {values}=parseArgs({options:{seconds:{type:'string',default:'60'}}});
const seconds=durationSeconds(values.seconds),root=resolve(import.meta.dirname,'..');
const config=process.env.E2E_COMPOSE_ENV?resolve(process.cwd(),process.env.E2E_COMPOSE_ENV)
  :resolve(root,'.local-backups/audit-compose.env');
const compose=['compose','-p','credentials-v3-audit','-f','compose.audit.yml','--env-file',config];
const docker=process.env.DOCKER_BIN??'docker';
function inspect(args){return execFileSync(docker,args,{cwd:root,stdio:['ignore','pipe','pipe']}).toString().trim();}
const backend=inspect([...compose,'ps','-q','backend']);
if(!/^[a-f0-9]{12,64}$/.test(backend)||inspect(['inspect','--format',
  '{{index .Config.Labels "com.docker.compose.project"}}',backend])!=='credentials-v3-audit')
  throw new Error('No se pudo confirmar la pertenencia al entorno audit.');
const fixture=JSON.parse(readFileSync(resolve(root,'e2e/test-results/fixture.json'),'utf8'));
if(!/@[^@]+\.test$/.test(fixture.superEmail))throw new Error('Se requiere un superadmin ficticio .test.');

const sessions=[],institutions=[],students=[],cases={};let report;
function session(value){if(!value?.token)throw new Error('No se pudo iniciar el piloto.');sessions.push(value);return value;}
async function student(){
  const email='pilot-'+randomUUID()+'@example.test',password='Pilot!'+randomBytes(24).toString('base64');
  const auth=session(await call('/api/auth/student/register',{email,password},null,'POST',201));
  const profile=await call('/api/me/profile',{fullName:'Estudiante ficticio de carga',country:'BO',documentType:'CI',
    documentNumber:randomUUID(),dateOfBirth:'2000-05-12',department:'La Paz'},auth.token,'PATCH');
  await verifyEmail(email);
  const result={...auth,profile,credentials:[],records:[]};students.push(result);return result;
}
function record(name,milliseconds,valid){
  const group=cases[name]??={samples:[],failures:0};group.samples.push(milliseconds);if(!valid)group.failures++;
}
function privateCase(name,path,token,validate,pdf=false){return {name,path,token,validate,pdf};}
const preparedAt=performance.now();
try{
  const platform=session(await call('/api/auth/platform/login',{email:fixture.superEmail,password:fixture.superPassword}));
  // Three global identities study at all institutions; each institution also has
  // an exclusively linked student to detect unintended cross-tenant disclosure.
  const shared=[];for(let index=0;index<3;index++)shared.push(await student());
  for(let index=0;index<3;index++){
    const suffix=randomUUID(),email='pilot-admin-'+suffix+'@example.test',slug='pilot-'+suffix;
    const password='Pilot!'+randomBytes(24).toString('base64');
    const registered=session(await call('/api/auth/organizations/register',{
      organizationSlug:slug,password,profile:organizationProfile('Institución ficticia del piloto',email,suffix),
    },null,'POST',201));
    await call('/api/platform/organizations/'+registered.tenantId+'/status',{
      status:'ACTIVE',reason:'Aprobación ficticia para ensayo de carga aislado',
    },platform.token,'PATCH');
    const admin=session(await call('/api/auth/login',{organizationSlug:slug,email,password}));
    const exclusive=await student(),members=[...shared,exclusive],credentials=[],records=[];
    const program=await call('/api/institution/academic/programs',{
      name:'Programa ficticio del piloto',kind:'Curso',period:'2026',active:true,
    },admin.token,'POST',201);
    for(const person of members){
      const linked=await call('/api/students/redeem',{code:person.profile.searchCode},admin.token);
      if(linked.id!==person.profile.id)throw new Error('La vinculación no conservó la identidad global.');
      const enrolled=await call('/api/institution/academic/records',{
        studentId:person.profile.id,programId:program.id,registrationCode:randomUUID(),enrolledOn:'2026-01-01',
      },admin.token,'POST',201);
      await call('/api/institution/academic/records/'+enrolled.id,{
        status:'COMPLETED',completedOn:'2026-11-01',result:'Aprobado',
      },admin.token,'PATCH');
      records.push(enrolled);person.records.push(enrolled);
      const draft=await call('/api/credentials',{studentId:person.profile.id,credentialType:'CERTIFICADO',
        title:'Certificado ficticio del piloto técnico'},admin.token,'POST',201);
      await call('/api/credentials/'+draft.id+'/generate-document',{},admin.token);
      const issued=await call('/api/credentials/'+draft.id+'/issue',{},admin.token,'PATCH');
      if(issued.status!=='ISSUED'||!/^[a-f0-9]{64}$/i.test(issued.documentHash))
        throw new Error('El piloto requiere expedientes con documentos reales generados.');
      credentials.push(issued);person.credentials.push(issued);
    }
    institutions.push({admin,exclusive,members,credentials,records});
  }
  // Check shared global histories before measuring; these accounts have three
  // certificates from different organizations, without duplicating identity.
  for(const person of shared){
    const history=await call('/api/me/credentials/page?size=10',null,person.token,'GET');
    if(!validPage(history,new Set(person.credentials.map(c=>c.id)),'credentialId'))
      throw new Error('El expediente compartido no conservó el aislamiento personal.');
    if(!exactIds(await call('/api/me/academic-records',null,person.token,'GET'),new Set(person.records.map(r=>r.id))))
      throw new Error('Las matrículas compartidas no conservaron la identidad global.');
  }
  const actors=institutions.flatMap((institution,institutionIndex)=>{
    const ids=new Set(institution.credentials.map(c=>c.id)),memberIds=new Set(institution.members.map(s=>s.profile.id));
    const person=institution.exclusive,document=person.credentials[0];
    const other=institutions[(institutionIndex+1)%institutions.length];
    return [
      {token:institution.admin.token,cases:[
        privateCase('tenantStudents','/api/students',institution.admin.token,body=>exactIds(body,memberIds)),
        privateCase('tenantCredentials','/api/credentials',institution.admin.token,body=>exactIds(body,ids)),
        privateCase('tenantAcademic','/api/institution/academic/records?size=10',institution.admin.token,
          body=>validPage(body,new Set(institution.records.map(r=>r.id)),'id')),
        {name:'crossTenantDocumentDenial',path:'/api/credentials/'+other.credentials[0].id+'/document',
          token:institution.admin.token,denial:true,expectedError:'Credencial no encontrada'},
      ]},
      {token:person.token,cases:[
        privateCase('personalHistory','/api/me/credentials/page?size=10',person.token,
          body=>validPage(body,new Set([document.id]),'credentialId')),
        privateCase('personalPdf','/api/me/credentials/'+document.id+'/document',person.token,
          bytes=>validPdf(bytes,document.documentHash),true),
        privateCase('personalAcademic','/api/me/academic-records',person.token,
          body=>exactIds(body,new Set(person.records.map(r=>r.id)))),
        {name:'crossStudentDocumentDenial',path:'/api/me/credentials/'+other.exclusive.credentials[0].id+'/document',
          token:person.token,denial:true,expectedError:'Documento no encontrado.'},
      ]},
    ];
  });
  const setupMs=Math.round(performance.now()-preparedAt),started=performance.now(),deadline=started+seconds*1000;
  let nextPublic=started,publicIndex=0;
  await Promise.all(actors.map(async(actor,actorIndex)=>{
    let step=0;
    while(performance.now()<deadline){
      const tick=performance.now();let selected;
      // At most 20 public queries/minute; the server's 60/minute limiter stays on.
      if(tick>=nextPublic){
        nextPublic=tick+3000;
        const document=institutions[publicIndex++%institutions.length].credentials[0];
        selected={name:'publicVerification',path:'/api/public/credentials/'+document.verificationCode,
          validate:body=>body?.verificationCode===document.verificationCode&&body.status==='ISSUED'};
      }else selected=actor.cases[(step++ + actorIndex)%actor.cases.length];
      let valid=false;
      try{
        const response=await fetch(base+selected.path,{redirect:'error',signal:AbortSignal.timeout(5000),
          headers:selected.token?{Authorization:'Bearer '+selected.token}:{}});
        // These legacy download routes intentionally return the same 400 for
        // missing and foreign documents. Preserve that tested API contract.
        if(selected.denial&&response.status===400&&response.headers.get('content-type')?.includes('application/json')){
          const body=await response.json();
          valid=response.headers.get('cache-control')?.includes('no-store')
            &&body.message===selected.expectedError&&!('id' in body)&&!('fullName' in body);
        }else if(!selected.denial&&response.ok){
          const privateCache=!selected.token||response.headers.get('cache-control')?.includes('no-store');
          if(selected.pdf&&response.headers.get('content-type')?.startsWith('application/pdf'))
            valid=privateCache&&selected.validate(Buffer.from(await response.arrayBuffer()));
          else if(!selected.pdf&&response.headers.get('content-type')?.includes('application/json'))
            valid=privateCache&&selected.validate(await response.json());
        }
      }catch{/* Never log bearer tokens, private bodies or document bytes. */}
      record(selected.name,performance.now()-tick,valid);
      const remaining=Math.min(1000-(performance.now()-tick),deadline-performance.now());
      if(remaining>0)await pause(remaining);
    }
  }));
  const elapsedMs=Math.round(performance.now()-started);
  const metrics=Object.fromEntries(Object.entries(cases).map(([name,value])=>[name,summarizeSamples(value.samples,value.failures)]));
  const groups=['tenantStudents','tenantCredentials','tenantAcademic','personalHistory','personalAcademic','personalPdf',
    'publicVerification','crossTenantDocumentDenial','crossStudentDocumentDenial'];
  const passed=groups.every(name=>metrics[name]?.requests>=5&&metrics[name].failures===0&&metrics[name].p95Ms<=3000);
  const requests=Object.values(metrics).reduce((sum,value)=>sum+value.requests,0);
  report={scope:'isolated-audit-paced-multitenant-pilot',passed,seconds,elapsedMs,setupMs,
    concurrentHttpClients:actors.length,activeAccounts:actors.length,organizations:institutions.length,
    globalStudents:students.length,sharedGlobalStudents:shared.length,
    studentInstitutionLinks:institutions.reduce((sum,value)=>sum+value.members.length,0),
    academicRecords:institutions.reduce((sum,value)=>sum+value.records.length,0),
    issuedPdfDocuments:institutions.reduce((sum,value)=>sum+value.credentials.length,0),
    globalIdentityPreserved:true,allHistoriesPopulated:true,publicQueriesPerMinuteCap:20,
    rateLimitsDisabledForTest:false,expectedPrivateDocumentDenialStatus:400,
    p95BudgetMs:3000,requests,requestsPerSecond:Number((requests*1000/elapsedMs).toFixed(2)),metrics,
    limitations:'Piloto acotado de lectura y descarga; no acredita 50–1000 usuarios, emisiones/OCR concurrentes ni capacidad comercial.'};
}finally{
  const cleanup=await Promise.allSettled(sessions.map(value=>call('/api/security/sessions/current',null,value.token,'DELETE',204)));
  if(cleanup.some(value=>value.status==='rejected'))throw new Error('No se pudieron cerrar todas las sesiones ficticias del piloto.');
}
writeFileSync(resolve(root,'e2e/test-results/load-tenant-pilot.json'),JSON.stringify(report,null,2)+'\n');
console.log(JSON.stringify(report,null,2));
if(!report.passed)process.exitCode=1;
