import {spawnSync} from 'node:child_process';
import {createHash} from 'node:crypto';
import {createRequire} from 'node:module';
import {readFileSync,mkdirSync,writeFileSync} from 'node:fs';
import {resolve,dirname} from 'node:path';
import {fileURLToPath,pathToFileURL} from 'node:url';

const advisory='https://github.com/advisories/GHSA-25mm-r35j-6hgm';
const expires='2026-12-15';
const consumers={
  'node_modules/pacote':{version:'21.5.1',file:'lib/fetcher.js',sha:'97dbf9a402ad3329c517aa35928da4c115a2e3a77b51f513729a8e253ee1144a'},
  'node_modules/node-gyp':{version:'12.4.0',file:'lib/install.js',sha:'f0a0017fec48692a8eb8922b6eaff8d12f4a4eb1af4e42f23efa3e8797dff2c3'},
};

/** The unpatched finding remains in the report; every other high/critical still fails. */
export function assessAudit(report,guard,now=new Date()) {
  if(report.error||!report.metadata?.vulnerabilities)throw new Error('npm audit did not return a complete inventory.');
  for(const severity of ['high','critical']){
    const count=report.metadata.vulnerabilities[severity];
    const listed=Object.values(report.vulnerabilities??{}).filter(item=>item.severity===severity).length;
    if(!Number.isInteger(count)||count<0||count!==listed)throw new Error('npm audit counts do not match the reported findings.');
  }
  const conditional=[],unresolved=[];
  for(const [name,item] of Object.entries(report.vulnerabilities??{})){
    if(!['high','critical'].includes(item.severity))continue;
    const known=name==='tar'&&item.severity==='high'&&guard&&now.toISOString().slice(0,10)<=expires
      &&Array.isArray(item.via)&&item.via.length===1&&typeof item.via[0]==='object'&&item.via[0].url===advisory;
    (known?conditional:unresolved).push({name,severity:item.severity,via:item.via, ...(known?{expires,reason:'Build-only tar 7.5.22; both pinned consumers use asynchronous extraction. The library is not patched.'}:{})});
  }
  return {rawCounts:report.metadata.vulnerabilities,conditional,unresolved};
}

export function verifiedAsyncConsumers(root,lock,production) {
  if(Object.values(production.metadata?.vulnerabilities??{}).some(n=>Number(n)>0))return false;
  const actual=Object.entries(lock.packages).filter(([,p])=>p.dependencies?.tar);
  if(actual.length!==Object.keys(consumers).length)return false;
  for(const [path,pkg] of actual){
    const expected=consumers[path];if(!expected||!pkg.dev||pkg.version!==expected.version)return false;
    const bytes=readFileSync(resolve(root,path,expected.file),'utf8').replace(/\r\n/g,'\n');
    if(createHash('sha256').update(bytes).digest('hex')!==expected.sha)return false;
    const require=createRequire(resolve(root,path,'package.json'));
    const tar=require('tar/package.json');if(tar.version!=='7.5.22')return false;
  }
  const tariffs=Object.entries(lock.packages).filter(([path])=>path.endsWith('/tar'));
  return tariffs.length>0&&tariffs.every(([,pkg])=>pkg.dev&&pkg.version==='7.5.22');
}

function audit(omitDev=false){
  if(!process.env.npm_execpath)throw new Error('Run this check using npm run audit:security.');
  const result=spawnSync(process.execPath,[process.env.npm_execpath,'audit','--json',...(omitDev?['--omit=dev']:[])],{encoding:'utf8',timeout:120000,maxBuffer:8*1024*1024});
  if(result.error||![0,1].includes(result.status))throw new Error('npm audit could not complete.');
  return JSON.parse(result.stdout);
}

if(process.argv[1]&&pathToFileURL(resolve(process.argv[1])).href===import.meta.url){
  const root=resolve(dirname(fileURLToPath(import.meta.url)),'..');
  const raw=audit(),production=audit(true),lock=JSON.parse(readFileSync(resolve(root,'package-lock.json'),'utf8'));
  const guard=verifiedAsyncConsumers(root,lock,production),summary=assessAudit(raw,guard);
  mkdirSync(resolve(root,'security-results'),{recursive:true});
  writeFileSync(resolve(root,'security-results/npm-audit.json'),JSON.stringify({checkedAt:new Date().toISOString(),raw,production,guard,summary},null,2)+'\n');
  console.log(JSON.stringify(summary,null,2));
  if(!production.metadata?.vulnerabilities||production.error||Object.values(production.metadata.vulnerabilities).some(n=>Number(n)>0)||summary.unresolved.length)process.exitCode=1;
}
