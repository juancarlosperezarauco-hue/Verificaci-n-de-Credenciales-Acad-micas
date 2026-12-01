import {test} from 'node:test';
import assert from 'node:assert/strict';
import {assessAudit} from '../audit-dependencies.mjs';

const entry={severity:'high',via:[{url:'https://github.com/advisories/GHSA-25mm-r35j-6hgm'}]};
const report={metadata:{vulnerabilities:{high:1,critical:0}},vulnerabilities:{tar:entry}};
const now=new Date('2026-12-01T12:00:00Z');
test('retains the raw high finding and applies only the reviewed build-only condition',()=>{
  const result=assessAudit(report,true,now);assert.equal(result.rawCounts.high,1);assert.equal(result.conditional.length,1);assert.equal(result.unresolved.length,0);
});
test('changed or unverified consumers and expired exceptions fail closed',()=>{
  assert.equal(assessAudit(report,false,now).unresolved.length,1);
  assert.equal(assessAudit(report,true,new Date('2026-12-16T00:00:00Z')).unresolved.length,1);
});
test('additional advisories, another package or any critical finding remain blocking',()=>{
  for(const vulnerabilities of [
    {tar:{...entry,via:[...entry.via,{url:'https://example.invalid/new-advisory'}]}},
    {other:entry},{tar:{...entry,severity:'critical'}},
  ]){
    const severity=Object.values(vulnerabilities)[0].severity;
    const metadata={vulnerabilities:{high:severity==='high'?1:0,critical:severity==='critical'?1:0}};
    assert.equal(assessAudit({metadata,vulnerabilities},true,now).unresolved.length,1);
  }
});
test('an unavailable or malformed audit is never treated as clean',()=>{
  assert.throws(()=>assessAudit({error:{code:'NETWORK'}},true,now));
  assert.throws(()=>assessAudit({},true,now));
  assert.throws(()=>assessAudit({...report,vulnerabilities:{}},true,now));
});
