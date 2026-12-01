import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { AuthService } from '../../core/auth.service';
import { OrganizationApi } from './organization.api';

describe('Concurrent access profile requests',()=>{
 let backend:HttpTestingController;let api:OrganizationApi;let token:string|null;
 const profile={userId:'a',tenantId:'tenant-a',role:'CUSTOM',permissions:['STUDENT_VIEW']};
 beforeEach(()=>{
  token='session-a';TestBed.configureTestingModule({providers:[provideHttpClient(),provideHttpClientTesting(),
   {provide:AuthService,useValue:{current:()=>token?{token}:null}}]});
  backend=TestBed.inject(HttpTestingController);api=TestBed.inject(OrganizationApi);
 });
 afterEach(()=>backend.verify());
 it('shares only simultaneous requests, then reads current permissions again',()=>{
  const received:unknown[]=[];
  for(let i=0;i<3;i++)api.me().subscribe(p=>received.push(p));
  backend.expectOne('/api/access/me').flush(profile);expect(received.length).toBe(3);
  api.me().subscribe();backend.expectOne('/api/access/me').flush({...profile,permissions:[]});
  expect(api.can('STUDENT_VIEW')).toBeFalse();
 });
 it('does not reuse a request or publish an old result after switching accounts',()=>{
  const old=jasmine.createSpy();api.me().subscribe(old);const first=backend.expectOne('/api/access/me');
  token='session-b';api.me().subscribe();const second=backend.expectOne('/api/access/me');
  second.flush({...profile,userId:'b',tenantId:'tenant-b',permissions:[]});first.flush(profile);
  expect(old).not.toHaveBeenCalled();expect(api.access()?.tenantId).toBe('tenant-b');
 });
 it('cancels a pending request when all consumers unsubscribe',()=>{
  const first=api.me().subscribe();const second=api.me().subscribe();const request=backend.expectOne('/api/access/me');
  first.unsubscribe();expect(request.cancelled).toBeFalse();second.unsubscribe();expect(request.cancelled).toBeTrue();
 });
 it('allows a fresh attempt after an HTTP failure',()=>{
  api.me().subscribe({error:()=>{}});backend.expectOne('/api/access/me').flush({}, {status:503,statusText:'Unavailable'});
  api.me().subscribe();backend.expectOne('/api/access/me').flush(profile);expect(api.access()?.userId).toBe('a');
 });
});
