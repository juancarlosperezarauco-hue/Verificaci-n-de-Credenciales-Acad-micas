import {test,expect} from '@playwright/test';

test('versioned assets compress correctly while private API and HTML remain uncached',async({request})=>{
 const home=await request.get('/');expect(home.status()).toBe(200);expect(home.headers()['cache-control']).toContain('no-cache');
 const asset=(await home.text()).match(/src="(main-[^"/]+\.js)"/)?.[1];expect(asset).toBeTruthy();
 const plain=await request.get('/'+asset,{headers:{'Accept-Encoding':'identity'}});
 const zipped=await request.get('/'+asset,{headers:{'Accept-Encoding':'gzip'}});
 expect(plain.status()).toBe(200);expect(zipped.headers()['content-encoding']).toBe('gzip');
 expect(zipped.headers()['cache-control']).toContain('immutable');
 expect(zipped.headers()['content-security-policy']).toContain("frame-ancestors 'none'");
 expect(Number(zipped.headers()['content-length'])).toBeLessThan(Number(plain.headers()['content-length']));
 expect((await zipped.body()).equals(await plain.body())).toBeTruthy();
 expect(zipped.headers()['server']).not.toMatch(/nginx\/[\d.]+/);
 const api=await request.get('/api/not-a-static-ABCDEFGH.js');
 expect(api.headers()['cache-control']??'').not.toContain('immutable');
 const privateJson=await request.get('/api/public/credentials/CRED-00000000000000000000000000000000',{headers:{'Accept-Encoding':'gzip'}});
 expect(privateJson.headers()['cache-control']).toContain('no-store');expect(privateJson.headers()['content-encoding']).toBeUndefined();
});
