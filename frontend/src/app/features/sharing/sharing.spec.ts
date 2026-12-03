import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ActivatedRoute, provideRouter } from '@angular/router';
import { BehaviorSubject } from 'rxjs';
import { CredentialSelection, ShareCandidate, shareToken, shareUrl } from './sharing.api';
import { StudentSharingPage } from './student-sharing.page';
import { PublicSharingPage } from './public-sharing.page';

const token='a'.repeat(43),otherToken='b'.repeat(43);
const candidate=(id:string):ShareCandidate=>({credentialId:id,organization:'Universidad ficticia',holderName:'Estudiante ficticio',credentialType:'DIPLOMA',title:'Diploma '+id,status:'ISSUED'});
describe('Credential sharing selection',()=>{
  it('deduplicates filtered results, preserves selection across pages, and adds atomically up to 200',()=>{
    const selection=new CredentialSelection();selection.add([candidate('a')]);selection.add([candidate('b'),candidate('a')]);expect(selection.items.map(c=>c.credentialId)).toEqual(['a','b']);
    expect(()=>selection.add(Array.from({length:200},(_,i)=>candidate('new'+i)))).toThrowError(/200/);expect(selection.items.length).toBe(2);selection.remove('a');expect(selection.has('a')).toBeFalse();selection.clear();expect(selection.items).toEqual([]);
  });
  it('keeps the secret in the fragment and never extracts query, profile or executable URLs',()=>{
    expect(shareUrl(token,'https://academic.test')).toBe('https://academic.test/shared-credentials#token='+token);
    expect(shareToken('https://someone.test/shared-credentials#token='+token)).toBe(token);
    for(const raw of ['https://a.test/shared-credentials?token='+token,'https://a.test/student/account#token='+token,'javascript:'+token,token+'x'])expect(shareToken(raw)).toBeNull();
  });
});
describe('Student sharing screen',()=>{
  let http:HttpTestingController;
  beforeEach(()=>{TestBed.configureTestingModule({providers:[provideRouter([]),provideHttpClient(),provideHttpClientTesting()]});http=TestBed.inject(HttpTestingController);});
  afterEach(()=>http.verify());
  function create(){const fixture=TestBed.createComponent(StudentSharingPage);fixture.detectChanges();http.expectOne('/api/me/credentials/filters').flush({institutions:[],years:[],types:[]});http.expectOne('/api/me/credentials/page?page=0&size=10').flush({items:[candidate('a')],total:11,page:0,size:10});http.expectOne('/api/me/credential-shares?page=0&size=10').flush({items:[],total:0,page:0,size:10});return {fixture,page:fixture.componentInstance};}
  it('preserves manual choices when paging and requests all matching results from the server',()=>{
    const {page}=create();page.toggle(candidate('a'));page.load(1);http.expectOne('/api/me/credentials/page?page=1&size=10').flush({items:[candidate('b')],total:11,page:1,size:10});expect(page.has('a')).toBeTrue();page.institution='tenant';page.year='2026';page.type='DIPLOMA';page.selectAll();const request=http.expectOne('/api/me/credential-shares/selection');expect(request.request.body).toEqual({institutionId:'tenant',year:2026,type:'DIPLOMA'});request.flush([candidate('a'),candidate('b')]);expect(page.selected().length).toBe(2);
  });
  it('creates only reviewed explicit IDs and lets the student explicitly choose no expiry',()=>{
    const {page}=create();page.toggle(candidate('a'));page.create();http.expectNone(r=>r.method==='POST');page.reviewing.set(true);page.create();const request=http.expectOne('/api/me/credential-shares');expect(request.request.body).toEqual({label:'',credentialIds:['a'],expiresInDays:null});request.flush({id:'share',token,expiresAt:null,count:1});http.expectOne('/api/me/credential-shares?page=0&size=10').flush({items:[],total:0,page:0,size:10});expect(page.generated()?.url).toContain('#token=');expect(page.selected()).toEqual([]);
  });
  it('does not silently lose the selection if select-all exceeds the server limit',()=>{
    const {page}=create();page.toggle(candidate('a'));page.selectAll();http.expectOne('/api/me/credential-shares/selection').flush({message:'Reduce los resultados para seleccionar hasta 200 documentos.'},{status:400,statusText:'Bad Request'});expect(page.selected().length).toBe(1);expect(page.error()).toContain('200');
  });
  it('requires confirmation to revoke and clears the displayed link when it is revoked',()=>{
    const {page}=create();page.generated.set({id:'share',url:shareUrl(token),qr:'',count:1,expiresAt:null});page.confirmation.set({action:'revoke',item:{id:'share',label:'Ensayo',status:'ACTIVE',count:1,createdAt:'2026-01-01',expiresAt:null}});http.expectNone(r=>r.method==='DELETE');page.confirm();expect(page.generated()).toBeNull();http.expectOne('/api/me/credential-shares/share').flush(null,{status:204,statusText:'No Content'});http.expectOne('/api/me/credential-shares?page=0&size=10').flush({items:[],total:0,page:0,size:10});expect(page.message()).toContain('Dejaste de compartir');
  });
});
describe('Public shared credential view',()=>{
  let http:HttpTestingController;let fragment:BehaviorSubject<string|null>;
  beforeEach(()=>{fragment=new BehaviorSubject<string|null>('token='+token);TestBed.configureTestingModule({providers:[provideRouter([]),provideHttpClient(),provideHttpClientTesting(),{provide:ActivatedRoute,useValue:{fragment}}]});http=TestBed.inject(HttpTestingController);});
  afterEach(()=>http.verify());
  it('sends the proof in a POST body and renders only selected document details without profile actions',()=>{
    const fixture=TestBed.createComponent(PublicSharingPage);const request=http.expectOne('/api/public/credential-shares/view');expect(request.request.method).toBe('POST');expect(request.request.body).toEqual({token});expect(request.request.urlWithParams).not.toContain(token);
    request.flush({items:[{...candidate('a'),issuerStatus:'ACTIVE',verificationCode:'CRED-example',signatureRecorded:false,testSignature:false}],expiresAt:null});fixture.detectChanges();const html=fixture.nativeElement as HTMLElement;expect(html.textContent).toContain('Diploma a');expect(html.querySelector('a[href*="/student/account"]')).toBeNull();expect(html.querySelector('a[href*="/verify/"]')).toBeNull();expect(html.textContent).not.toContain('Editar');expect(document.querySelector('meta[name="robots"]')?.getAttribute('content')).toContain('noindex');fixture.destroy();
  });
  it('cancels a stale lookup when a different QR is opened and clears prior results on failure',()=>{
    const fixture=TestBed.createComponent(PublicSharingPage);const initial=http.expectOne('/api/public/credential-shares/view');fragment.next('token='+otherToken);expect(initial.cancelled).toBeTrue();http.expectOne('/api/public/credential-shares/view').flush({message:'No disponible'},{status:404,statusText:'Not Found'});expect(fixture.componentInstance.result()).toBeNull();expect(fixture.componentInstance.error()).toContain('vencido');
  });
  it('only downloads through the selected proof API and clears a prior hash result before comparing again',()=>{
    const fixture=TestBed.createComponent(PublicSharingPage);const row={...candidate('a'),issuerStatus:'ACTIVE',institutionType:'UNIVERSIDAD',verificationCode:'code',signatureRecorded:false,testSignature:false};http.expectOne('/api/public/credential-shares/view').flush({items:[row],expiresAt:null});const page=fixture.componentInstance;
    page.download(row);const download=http.expectOne('/api/public/credential-shares/documents/a');expect(download.request.body).toEqual({token});download.flush(new Blob(),{status:404,statusText:'Not Found'});expect(page.operationError()).toContain('compartido');
    const file=new File(['%PDF-1.7'],'received.pdf',{type:'application/pdf'});page.compare({target:{files:[file],value:'x'}} as unknown as Event,row);const check=http.expectOne('/api/public/credential-shares/check-document/a');expect((check.request.body as FormData).get('token')).toBe(token);check.flush({hashMatches:false,signature:{status:'UNSIGNED'},registryStatus:'ISSUED',issuerStatus:'ACTIVE',testSignature:false});expect(page.checks()['a'].hashMatches).toBeFalse();page.compare({target:{files:[file],value:'x'}} as unknown as Event,row);expect(page.checks()['a']).toBeUndefined();http.expectOne('/api/public/credential-shares/check-document/a').flush({message:'No disponible'},{status:404,statusText:'Not Found'});
  });
});
