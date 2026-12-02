import {spawnSync} from 'node:child_process';
import {mkdirSync,writeFileSync} from 'node:fs';
import {resolve,dirname} from 'node:path';
import {fileURLToPath,pathToFileURL} from 'node:url';

/** All high/critical findings remain blocking, including development dependencies. */
export function assessAudit(report) {
  if(report.error||!report.metadata?.vulnerabilities)throw new Error('npm audit did not return a complete inventory.');
  for(const severity of ['high','critical']){
    const count=report.metadata.vulnerabilities[severity];
    const listed=Object.values(report.vulnerabilities??{}).filter(item=>item.severity===severity).length;
    if(!Number.isInteger(count)||count<0||count!==listed)throw new Error('npm audit counts do not match the reported findings.');
  }
  const unresolved=[];
  for(const [name,item] of Object.entries(report.vulnerabilities??{})){
    if(!['high','critical'].includes(item.severity))continue;
    unresolved.push({name,severity:item.severity,via:item.via});
  }
  return {rawCounts:report.metadata.vulnerabilities,unresolved};
}

function audit(omitDev=false){
  if(!process.env.npm_execpath)throw new Error('Run this check using npm run audit:security.');
  const result=spawnSync(process.execPath,[process.env.npm_execpath,'audit','--json',...(omitDev?['--omit=dev']:[])],{encoding:'utf8',timeout:120000,maxBuffer:8*1024*1024});
  if(result.error||![0,1].includes(result.status))throw new Error('npm audit could not complete.');
  return JSON.parse(result.stdout);
}

if(process.argv[1]&&pathToFileURL(resolve(process.argv[1])).href===import.meta.url){
  const root=resolve(dirname(fileURLToPath(import.meta.url)),'..');
  const raw=audit(),production=audit(true),summary=assessAudit(raw);
  mkdirSync(resolve(root,'security-results'),{recursive:true});
  writeFileSync(resolve(root,'security-results/npm-audit.json'),JSON.stringify({checkedAt:new Date().toISOString(),raw,production,summary},null,2)+'\n');
  console.log(JSON.stringify(summary,null,2));
  if(!production.metadata?.vulnerabilities||production.error||Object.values(production.metadata.vulnerabilities).some(n=>Number(n)>0)||summary.unresolved.length)process.exitCode=1;
}
