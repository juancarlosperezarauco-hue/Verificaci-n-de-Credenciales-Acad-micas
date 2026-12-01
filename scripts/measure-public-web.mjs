// Controlled public-page laboratory. Never sends load to AWS or private accounts.
import {createServer} from 'node:http';
import {readFileSync,existsSync,realpathSync,writeFileSync,mkdirSync} from 'node:fs';
import {resolve,extname,sep,dirname} from 'node:path';
import {parseArgs} from 'node:util';
import {chromium} from '../e2e/node_modules/@playwright/test/index.mjs';
const {values}=parseArgs({options:{plain:{type:'boolean',default:false},'chrome-channel':{type:'string'},output:{type:'string',default:'.local-backups/web-laboratory.json'}}});
const root=realpathSync(resolve('frontend/dist/frontend/browser'));
const server=createServer((request,response)=>{
 const path=resolve(root,'.'+decodeURIComponent(new URL(request.url,'http://localhost').pathname));
 if(path!==root&&!path.startsWith(root+sep)){response.writeHead(403);response.end();return;}
 const original=existsSync(path)&&extname(path)?path:resolve(root,'index.html');
 if(!realpathSync(original).startsWith(root+sep)){response.writeHead(403);response.end();return;}
 let file=original;
 if(!values.plain&&request.headers['accept-encoding']?.includes('gzip')&&existsSync(file+'.gz')){
  file+='.gz';response.setHeader('Content-Encoding','gzip');response.setHeader('Vary','Accept-Encoding');
 }
 response.setHeader('Content-Type',({'.js':'text/javascript','.css':'text/css','.html':'text/html; charset=utf-8','.svg':'image/svg+xml'})[extname(original)]??'application/octet-stream');
 const bytes=readFileSync(file);response.setHeader('Content-Length',bytes.length);response.end(bytes);
});
await new Promise(ready=>server.listen(0,'127.0.0.1',ready));
const browser=await chromium.launch({headless:true,...(values['chrome-channel']?{channel:values['chrome-channel']}:{})});
const samples=[];
try{
 for(const [device,width,height] of [['desktop',1440,1000],['mobile-viewport',360,800]]){
  const context=await browser.newContext({viewport:{width,height}});const page=await context.newPage();
  const cdp=await context.newCDPSession(page);await cdp.send('Network.enable');
  await cdp.send('Network.setCacheDisabled',{cacheDisabled:true});
  await cdp.send('Network.emulateNetworkConditions',{offline:false,latency:150,downloadThroughput:200000,uploadThroughput:64000,connectionType:'cellular3g'});
  await cdp.send('Emulation.setCPUThrottlingRate',{rate:4});
  await page.addInitScript(()=>{
   window.__auditVitals={lcp:0,cls:0};
   new PerformanceObserver(list=>{for(const entry of list.getEntries())window.__auditVitals.lcp=entry.startTime;}).observe({type:'largest-contentful-paint',buffered:true});
   new PerformanceObserver(list=>{for(const entry of list.getEntries())if(!entry.hadRecentInput)window.__auditVitals.cls+=entry.value;}).observe({type:'layout-shift',buffered:true});
  });
  await page.goto(`http://127.0.0.1:${server.address().port}`,{waitUntil:'networkidle'});
  await page.bringToFront();
  await page.waitForFunction(()=>window.__auditVitals.lcp>0,{},{timeout:15000});
  await page.waitForTimeout(500);
  const metrics=await page.evaluate(()=>{
   const navigation=performance.getEntriesByType('navigation')[0];const resources=performance.getEntriesByType('resource');
   return {lcpMs:Math.round(window.__auditVitals.lcp),cls:window.__auditVitals.cls,
    fcpMs:performance.getEntriesByName('first-contentful-paint')[0]?.startTime?Math.round(performance.getEntriesByName('first-contentful-paint')[0].startTime):null,ttfbMs:Math.round(navigation.responseStart),
    transferredBytes:Math.round(navigation.transferSize+resources.reduce((sum,entry)=>sum+entry.transferSize,0)),requests:resources.length+1,
    horizontalOverflow:document.documentElement.scrollWidth>innerWidth};
  });samples.push({device,...metrics});await context.close();
 }
 const output=resolve(values.output);mkdirSync(dirname(output),{recursive:true});
 const report={scope:'synthetic-public-static-page',sampleSizePerViewport:1,gzip:!values.plain,coldCache:true,latencyMs:150,downloadBytesPerSecond:200000,cpuSlowdown:4,inp:null,
  limitation:'Laboratory snapshots, not field p75 or a capacity measurement. Identical current build isolates compression, not every historical code change.',samples};
 writeFileSync(output,JSON.stringify(report,null,2));console.log(JSON.stringify(report));
}finally{await browser.close();server.close();}
