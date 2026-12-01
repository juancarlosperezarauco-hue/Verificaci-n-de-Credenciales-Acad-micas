import { TestBed } from '@angular/core/testing';
import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { AuthService } from './auth.service';
import { authInterceptor } from './auth.interceptor';

describe('Bearer token boundaries', () => {
  let http: HttpClient;let backend: HttpTestingController;
  beforeEach(() => {
    TestBed.configureTestingModule({providers:[provideHttpClient(withInterceptors([authInterceptor])),
      provideHttpClientTesting(),{provide:AuthService,useValue:{token:()=> 'fictional-session-token'}}]});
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
});
