import { TestBed } from '@angular/core/testing';
import { ActivatedRouteSnapshot, Router, RouterStateSnapshot, provideRouter } from '@angular/router';
import { AuthService } from './auth.service';
import { authGuard, studentGuard, permissionGuard } from './auth.guard';
import { HttpErrorResponse } from '@angular/common/http';
import { firstValueFrom, Observable, throwError, of } from 'rxjs';
import { OrganizationApi } from '../features/organization/organization.api';

describe('Access separated by account type', () => {
  let role: string | null;
  beforeEach(() => {
    role = null;
    TestBed.configureTestingModule({
      providers: [provideRouter([]), { provide: AuthService, useValue: {
        isAuthenticated: () => role !== null,
        current: () => role ? { role } : null,
      }}],
    });
  });
  const route = {} as ActivatedRouteSnapshot;
  const state = {} as RouterStateSnapshot;
  it('sends anonymous users to the corresponding login', () => {
    TestBed.runInInjectionContext(() => {
      expect(String(authGuard(route,state))).toBe('/login');
      expect(String(studentGuard(route,state))).toBe('/student/login');
    });
  });
  it('keeps a student out of institution management', () => {
    role = 'STUDENT';
    TestBed.runInInjectionContext(() => {
      expect(studentGuard(route,state)).toBeTrue();
      expect(String(authGuard(route,state))).toBe('/student/account');
    });
  });
  it('keeps institutional staff out of the personal student account', () => {
    role = 'ADMIN';
    TestBed.runInInjectionContext(() => {
      expect(authGuard(route,state)).toBeTrue();
      expect(String(studentGuard(route,state))).toBe('/dashboard');
    });
  });
});

describe('Module access with alternative permissions',()=>{
 it('allows one matching permission and rejects an unrelated permission',async()=>{
   let permissions=['TEMPLATE_VIEW'];
   TestBed.configureTestingModule({providers:[provideRouter([]),{provide:AuthService,useValue:{isAuthenticated:()=>true,current:()=>({token:'test'})}},{provide:OrganizationApi,useValue:{me:()=>of({permissions,role:'CUSTOM',onboarding:false})}}]});
   const route={data:{anyPermissions:['CREDENTIAL_VIEW','TEMPLATE_VIEW']}} as unknown as ActivatedRouteSnapshot;
   const result=()=>TestBed.runInInjectionContext(()=>permissionGuard(route,{url:'/activities/templates'} as RouterStateSnapshot)) as Observable<unknown>;
   expect(await firstValueFrom(result())).toBeTrue();permissions=['AUDIT_VIEW'];expect(String(await firstValueFrom(result()))).toBe('/access-denied');
 });
});

describe('Access lookup failures',()=>{
  let logout:jasmine.Spy;
  let failure:HttpErrorResponse;
  beforeEach(()=>{
    logout=jasmine.createSpy('logout');
    TestBed.configureTestingModule({providers:[provideRouter([]),
      {provide:AuthService,useValue:{isAuthenticated:()=>true,current:()=>({token:'current'}),logout}},
      {provide:OrganizationApi,useValue:{me:()=>throwError(()=>failure),access:{set:jasmine.createSpy()}}},
    ]});
  });
  async function destination(){
    const result=TestBed.runInInjectionContext(()=>permissionGuard(
      {data:{permission:'STUDENT_VIEW'}} as unknown as ActivatedRouteSnapshot,
      {url:'/students'} as RouterStateSnapshot));
    return String(await firstValueFrom(result as Observable<unknown>));
  }
  it('preserves authentication on network and server failures and offers a retry',async()=>{
    for(const status of [0,429,503]){
      failure=new HttpErrorResponse({status});
      expect(await destination()).toBe('/connection-error?returnTo=%2Fstudents');
      expect(logout).not.toHaveBeenCalled();
    }
  });
  it('keeps authenticated permission denials separate from expired sessions',async()=>{
    failure=new HttpErrorResponse({status:403});
    expect(await destination()).toBe('/access-denied');expect(logout).not.toHaveBeenCalled();
    failure=new HttpErrorResponse({status:401,error:{code:'AUTHENTICATION_REQUIRED'}});
    expect(await destination()).toBe('/login?reason=expired');expect(logout).toHaveBeenCalledTimes(1);
  });
});
