import { TestBed } from '@angular/core/testing';
import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { AuthService } from './auth.service';
import { authInterceptor } from './auth.interceptor';
import { Router } from '@angular/router';

describe('Bearer token boundaries', () => {
  let http: HttpClient;let backend: HttpTestingController;
  let token: string | null;
  let role: string;
  let logout: jasmine.Spy;
  let navigate: jasmine.Spy;
  beforeEach(() => {
    token='fictional-session-token';role='STUDENT';
    logout=jasmine.createSpy('logout').and.callFake(()=>token=null);
    navigate=jasmine.createSpy('navigate').and.returnValue(Promise.resolve(true));
    TestBed.configureTestingModule({providers:[provideHttpClient(withInterceptors([authInterceptor])),
      provideHttpClientTesting(),{provide:AuthService,useValue:{token:()=>token,current:()=>({role}),logout}},
      {provide:Router,useValue:{navigate}}]});
    http=TestBed.inject(HttpClient);backend=TestBed.inject(HttpTestingController);
  });
  afterEach(()=>backend.verify());
  it('never sends the session token to external origins or static resources',()=>{
    for(const url of ['https://external.example/api/private','//external.example/api/private','/assets/logo.svg']) {
      http.get(url).subscribe();const request=backend.expectOne(url);
      expect(request.request.headers.has('Authorization')).withContext(url).toBeFalse();request.flush({});
    }
  });
  it('attaches the bearer only to the owned private API',()=>{
    for(const url of ['/api/access/me',location.origin+'/api/access/me']) {
      http.get(url).subscribe();const request=backend.expectOne(url);
      expect(request.request.headers.get('Authorization')).toBe('Bearer fictional-session-token');request.flush({});
    }
  });
  it('keeps public verification and login free of stored authorization',()=>{
    for(const url of ['/api/public/credentials/CRED-TEST','/api/auth/platform/login']) {
      http.get(url,{headers:{Authorization:'Bearer fictional-session-token'}}).subscribe();const request=backend.expectOne(url);
      expect(request.request.headers.has('Authorization')).toBeFalse();request.flush({});
    }
  });
  it('returns each account type to its own login when the current session expires',()=>{
    for(const [account,login] of [['STUDENT','/student/login'],['SUPER_ADMIN','/superadmin/login'],['TENANT_ADMIN','/login']]) {
      token='fictional-session-token';role=account;
      http.get('/api/access/me').subscribe({error:()=>{}});
      backend.expectOne('/api/access/me').flush({code:'AUTHENTICATION_REQUIRED'},{status:401,statusText:'Unauthorized'});
      expect(token).toBeNull();
      expect(navigate).toHaveBeenCalledWith([login],{queryParams:{reason:'expired'},replaceUrl:true});
    }
    expect(logout).toHaveBeenCalledTimes(3);
  });
  it('does not invalidate sessions for permission errors, failed password confirmation or network failure',()=>{
    for(const status of [0,401,403,429,503]) {
      http.post('/api/me/security/password',{}).subscribe({error:()=>{}});
      const request=backend.expectOne('/api/me/security/password');
      if(status===0)request.error(new ProgressEvent('error'));
      else request.flush({message:'Solicitud rechazada.'},{status,statusText:'Rejected'});
    }
    expect(logout).not.toHaveBeenCalled();expect(navigate).not.toHaveBeenCalled();
  });
  it('ignores stale responses, explicit different credentials and public authentication errors',()=>{
    http.get('/api/access/me').subscribe({error:()=>{}});
    const old=backend.expectOne('/api/access/me');token='new-session';
    old.flush({code:'AUTHENTICATION_REQUIRED'},{status:401,statusText:'Unauthorized'});
    for(const url of ['/api/access/me','/api/auth/platform/login','/api/public/credentials/CRED-TEST','https://external.example/api/private']) {
      http.get(url,{headers:{Authorization:'Bearer different-session'}}).subscribe({error:()=>{}});
      backend.expectOne(url).flush({code:'AUTHENTICATION_REQUIRED'},{status:401,statusText:'Unauthorized'});
    }
    expect(token).toBe('new-session');expect(logout).not.toHaveBeenCalled();
  });
});
