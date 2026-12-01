import {createHash} from 'node:crypto';

export function durationSeconds(value){
  if(!/^\d+$/.test(value)||Number(value)<60||Number(value)>120)
    throw new Error('El piloto admite entre 60 y 120 segundos.');
  return Number(value);
}

export function exactIds(rows,expected,idField='id'){
  return Array.isArray(rows)&&rows.length===expected.size
    &&new Set(rows.map(row=>row?.[idField])).size===expected.size
    &&rows.every(row=>expected.has(row?.[idField]));
}

export function validPage(body,expected,idField){
  return body?.total===expected.size&&body.page===0&&body.size===10&&exactIds(body.items,expected,idField);
}

export function validPdf(bytes,hash){
  return bytes.length>=5&&bytes.length<=10*1024*1024&&bytes.subarray(0,5).toString()==='%PDF-'
    &&createHash('sha256').update(bytes).digest('hex')===hash;
}

export function summarizeSamples(samples,failures){
  const sorted=[...samples].sort((a,b)=>a-b);
  const percentile=value=>Math.round(sorted[Math.max(0,Math.ceil(sorted.length*value)-1)]??0);
  return {requests:sorted.length,failures,p50Ms:percentile(.5),p95Ms:percentile(.95),
    p99Ms:percentile(.99),maxMs:Math.round(sorted.at(-1)??0)};
}
