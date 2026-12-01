import {test} from 'node:test';
import assert from 'node:assert/strict';
import {createHash} from 'node:crypto';
import {durationSeconds,exactIds,validPage,validPdf,summarizeSamples} from '../lib/pilot-load.mjs';

test('duration bounds prevent accidental unbounded workloads',()=>{
  assert.equal(durationSeconds('60'),60);assert.equal(durationSeconds('120'),120);
  for(const value of ['0','59','121','Infinity','60.5','1e2','-60'])assert.throws(()=>durationSeconds(value));
});
test('scope checks reject foreign IDs, duplicates and incomplete responses',()=>{
  const expected=new Set(['own-a','own-b']);
  assert.equal(exactIds([{id:'own-b'},{id:'own-a'}],expected),true);
  for(const rows of [[{id:'own-a'},{id:'foreign'}],[{id:'own-a'},{id:'own-a'}],[],null])
    assert.equal(exactIds(rows,expected),false);
  const credentialPage={items:[{credentialId:'own-a'},{credentialId:'own-b'}],total:2,page:0,size:10};
  assert.equal(validPage(credentialPage,expected,'credentialId'),true);
  assert.equal(validPage(credentialPage,expected,'id'),false);
  assert.equal(validPage({...credentialPage,total:3},expected,'credentialId'),false);
  assert.equal(validPage({items:[{id:'own-a'},{id:'own-b'}],total:2,page:0,size:10},expected,'id'),true);
});
test('PDF traffic must contain the original registered bytes',()=>{
  const bytes=Buffer.from('%PDF-1.7\nFictional fixture'),hash=createHash('sha256').update(bytes).digest('hex');
  assert.equal(validPdf(bytes,hash),true);
  assert.equal(validPdf(Buffer.concat([bytes,Buffer.from('changed')]),hash),false);
  assert.equal(validPdf(Buffer.from('<html>error</html>'),hash),false);
});
test('latencies report nearest-rank percentiles and retain failure counts',()=>{
  const samples=[1000,...Array(98).fill(10),100],result=summarizeSamples(samples,2);
  assert.deepEqual(result,{requests:100,failures:2,p50Ms:10,p95Ms:10,p99Ms:100,maxMs:1000});
  assert.equal(samples[0],1000);assert.equal(samples.at(-1),100);
});
