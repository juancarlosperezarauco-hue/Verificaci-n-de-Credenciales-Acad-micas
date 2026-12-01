import { fakeAsync, tick, TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter, Router, ActivatedRouteSnapshot, RouterStateSnapshot } from '@angular/router';
import { firstValueFrom, Observable, of } from 'rxjs';
import { Dialog } from '@angular/cdk/dialog';
import { AuthService } from '../../core/auth.service';
import { permissionGuard } from '../../core/auth.guard';
import { OrganizationRegisterPage } from './organization-register.page';
import { OrganizationTeamPage } from './organization-team.page';
import { PlatformOrganizationsPage } from './platform-organizations.page';
import { buildDetailsForm, toDetails } from './organization.form';
import { OrganizationApi } from './organization.api';
import { AccessLoginPage } from './access-login.page';
import { InstitutionPage } from '../institution/institution.page';

describe('Organization workflows',()=>{
 let http:HttpTestingController;let auth:{save:jasmine.Spy;isAuthenticated:()=>boolean;logout:jasmine.Spy;current:()=>null};
 const values={legalName:'Colegio de pruebas',institutionType:'COLEGIO',educationLevels:['SECUNDARIA'],country:'bo',region:'Santa Cruz',address:'Av. Educación 100',phone:'70000000',contactEmail:'contacto@colegio.test',website:'https://colegio.test',domain:'colegio.test',taxId:'123456',educationLicense:'EDU-123',ministryRegistration:'',accreditation:'',representativeName:'Ana Pérez',documentType:'CI',documentNumber:'1234567',position:'Directora',representativeEmail:'ana@colegio.test',representativePhone:'70000001',organizationSlug:'colegio-prueba',password:'PasswordPrueba123!',confirmPassword:'PasswordPrueba123!'};
 beforeEach(()=>{auth={save:jasmine.createSpy(),isAuthenticated:()=>true,logout:jasmine.createSpy(),current:()=>null};
 TestBed.configureTestingModule({providers:[provideRouter([]),provideHttpClient(),provideHttpClientTesting(),{provide:AuthService,useValue:auth}]});http=TestBed.inject(HttpTestingController);});
 afterEach(()=>http.verify());
 it('validates every step and sends the real nested registration contract',()=>{
  const fixture=TestBed.createComponent(OrganizationRegisterPage);const page=fixture.componentInstance;fixture.detectChanges();
  page.next();expect(page.step()).toBe(0);expect(page.error()).toContain('campos');
  page.form.patchValue({...values,educationLevels:[]});for(let i=0;i<4;i++)page.next();expect(page.step()).toBe(4);
  page.confirmed.set(true);page.submit();
  const req=http.expectOne('/api/auth/organizations/register');expect(req.request.body.profile.representative.fullName).toBe('Ana Pérez');
  expect(req.request.body.profile.country).toBe('BO');expect(req.request.body.profile.educationLevels).toEqual([]);
  expect(req.request.body.profile.confirmPassword).toBeUndefined();
  req.flush({message:'Duplicado'},{status:409,statusText:'Conflict'});
  expect(page.error()).toContain('registrado');expect(page.loading()).toBeFalse();expect(auth.save).not.toHaveBeenCalled();
 });
 it('blocks mismatching passwords and registration without explicit confirmation',()=>{
  const page=TestBed.createComponent(OrganizationRegisterPage).componentInstance;page.form.patchValue({...values,confirmPassword:'OtraPassword123!'});
  page.step.set(3);page.next();expect(page.step()).toBe(3);expect(page.error()).toContain('coinciden');
  page.step.set(4);page.submit();http.expectNone('/api/auth/organizations/register');
 });
 it('rejects malformed country and unsafe website while allowing empty education levels',()=>{
  const form=buildDetailsForm();form.patchValue({...values,country:'Bolivia',website:'javascript:alert(1)',educationLevels:[]});
  expect(form.get('country')?.invalid).toBeTrue();expect(form.get('website')?.invalid).toBeTrue();expect(form.get('educationLevels')?.valid).toBeTrue();
 });
 it('guards direct routes using server permissions and rejects students from team management',async()=>{
  const route={data:{roles:['ADMIN','TENANT_ADMIN']}} as unknown as ActivatedRouteSnapshot;
  const result=TestBed.runInInjectionContext(()=>permissionGuard(route,{} as RouterStateSnapshot)) as Observable<boolean>;
  const resolved=firstValueFrom(result);http.expectOne('/api/access/me').flush({userId:'student',tenantId:null,role:'STUDENT',permissions:[]});
  expect(String(await resolved)).toBe('/access-denied');
 });
 it('allows an employee only when the required permission exists',async()=>{
  const route={data:{permission:'CREDENTIAL_VIEW'}} as unknown as ActivatedRouteSnapshot;
  const result=TestBed.runInInjectionContext(()=>permissionGuard(route,{} as RouterStateSnapshot)) as Observable<boolean>;
  const resolved=firstValueFrom(result);http.expectOne('/api/access/me').flush({userId:'staff',tenantId:'tenant',role:'CUSTOM',permissions:['CREDENTIAL_VIEW']});
  expect(await resolved).toBeTrue();expect(TestBed.inject(OrganizationApi).can('CREDENTIAL_CREATE')).toBeFalse();
 });
 it('loads real roles and creates employees without accepting a global role',()=>{
  const fixture=TestBed.createComponent(OrganizationTeamPage);const page=fixture.componentInstance;
  http.expectOne('/api/access/users').flush([]);http.expectOne('/api/access/roles').flush([{id:'role-1',name:'Docente',permissions:['STUDENT_VIEW']}]);http.expectOne('/api/access/permissions').flush(['STUDENT_VIEW']);
  fixture.detectChanges();page.userForm.setValue({fullName:'Docente Uno',email:'docente@test.edu',password:'PasswordPrueba123!',roleIds:['role-1']});page.saveUser();
  const req=http.expectOne('/api/access/users');expect(req.request.method).toBe('POST');expect(req.request.body.roleIds).toEqual(['role-1']);expect(req.request.body.role).toBeUndefined();
  req.flush({message:'Error'},{status:409,statusText:'Conflict'});expect(page.error()).toContain('registrado');expect(page.busy()).toBeFalse();
 });
 it('reactivates internal users only after confirmation and refreshes the list',()=>{
  const fixture=TestBed.createComponent(OrganizationTeamPage);const page=fixture.componentInstance;
  const user={id:'worker',fullName:'Docente Uno',email:'docente@test.edu',active:false,role:'CUSTOM',roleIds:[]};
  http.expectOne('/api/access/users').flush([user]);http.expectOne('/api/access/roles').flush([]);http.expectOne('/api/access/permissions').flush([]);
  fixture.detectChanges();expect(fixture.nativeElement.textContent).toContain('Reactivar usuario');
  const dialog=spyOn(fixture.debugElement.injector.get(Dialog),'open').and.returnValue({closed:of(false)} as never);
  page.enable(user);http.expectNone('/api/access/users/worker/enable');
  dialog.and.returnValue({closed:of(true)} as never);page.enable(user);
  const request=http.expectOne('/api/access/users/worker/enable');expect(request.request.method).toBe('PATCH');request.flush(null);
  http.expectOne('/api/access/users').flush([{...user,active:true}]);http.expectOne('/api/access/roles').flush([]);http.expectOne('/api/access/permissions').flush([]);
  fixture.detectChanges();expect(fixture.nativeElement.textContent).not.toContain('Reactivar usuario');
  expect(page.notice()).toContain('iniciar sesión nuevamente');
 });
 it('labels the protected institutional administrator and offers no ordinary state actions',()=>{
  const fixture=TestBed.createComponent(OrganizationTeamPage);
  http.expectOne('/api/access/users').flush([{id:'admin',fullName:'Ana',email:'ana@test.edu',active:true,role:'TENANT_ADMIN',roleIds:[]}]);
  http.expectOne('/api/access/roles').flush([]);http.expectOne('/api/access/permissions').flush([]);fixture.detectChanges();
  const employee=fixture.nativeElement.querySelector('article');
  expect(employee.textContent).toContain('Administrador institucional');
  expect(employee.textContent).toContain('Cuenta protegida');expect(employee.querySelector('button')).toBeNull();
 });
 it('filters and pages organizations on the server with debounced search',fakeAsync(()=>{
  const fixture=TestBed.createComponent(PlatformOrganizationsPage);const page=fixture.componentInstance;
  const response={items:[],total:0,page:0,size:10,counts:{total:2,active:1,pendingReview:1}};
  http.expectOne(r=>r.url==='/api/platform/organizations/page').flush(response);
  page.changeStatus('PENDING_REVIEW');const filtered=http.expectOne(r=>r.url==='/api/platform/organizations/page');
  expect(filtered.request.params.get('status')).toBe('PENDING_REVIEW');filtered.flush(response);
  page.search('nor');page.search('norte');tick(299);http.expectNone(r=>r.url==='/api/platform/organizations/page');tick(1);
  const searched=http.expectOne(r=>r.url==='/api/platform/organizations/page');expect(searched.request.params.get('q')).toBe('norte');expect(searched.request.params.get('size')).toBe('10');searched.flush(response);
  expect(page.total()).toBe(0);expect(page.counts()?.total).toBe(2);
 }));
 it('explains invalid login credentials without reporting an expired session',()=>{
  const page=TestBed.createComponent(AccessLoginPage).componentInstance;
  page.form.setValue({organizationSlug:'colegio-prueba',email:'docente@test.edu',password:'PasswordPrueba123!'});
  page.submit();http.expectOne('/api/auth/login').flush({}, {status:401,statusText:'Unauthorized'});
  expect(page.error()).toContain('datos de acceso');expect(page.loading()).toBeFalse();expect(auth.save).not.toHaveBeenCalled();
 });
 it('hides team mutation forms when the initial load fails and recovers on retry',()=>{
  const fixture=TestBed.createComponent(OrganizationTeamPage);const page=fixture.componentInstance;
  const users=http.expectOne('/api/access/users');const roles=http.expectOne('/api/access/roles');const permissions=http.expectOne('/api/access/permissions');
  roles.flush([]);permissions.flush([]);users.flush({}, {status:503,statusText:'Unavailable'});fixture.detectChanges();
  expect(page.ready()).toBeFalse();expect(fixture.nativeElement.querySelector('form')).toBeNull();
  page.roleForm.setValue({name:'Docente'});page.saveRole();http.expectNone('/api/access/roles');
  page.load();http.expectOne('/api/access/users').flush([]);http.expectOne('/api/access/roles').flush([]);http.expectOne('/api/access/permissions').flush([]);fixture.detectChanges();
  expect(page.ready()).toBeTrue();expect(fixture.nativeElement.querySelector('form')).not.toBeNull();
 });
 it('allows institutional branding edits for a custom role with update permission',()=>{
  const page=TestBed.createComponent(InstitutionPage).componentInstance;const api=TestBed.inject(OrganizationApi);
  api.access.set({userId:'staff',tenantId:'tenant',role:'CUSTOM',permissions:['ORGANIZATION_VIEW']});expect(page.canEdit()).toBeFalse();
  api.access.set({userId:'staff',tenantId:'tenant',role:'CUSTOM',permissions:['ORGANIZATION_VIEW','ORGANIZATION_UPDATE']});expect(page.canEdit()).toBeTrue();
 });
 it('omits education levels from registration and review and allows the first step without them',()=>{
  const fixture=TestBed.createComponent(OrganizationRegisterPage);const page=fixture.componentInstance;fixture.detectChanges();
  expect(fixture.nativeElement.querySelector('input[type="checkbox"]')).toBeNull();
  expect(page.sections.flatMap(s=>s.fields).some(f=>f.key==='educationLevels')).toBeFalse();
  page.form.patchValue({legalName:'Instituto de prueba',institutionType:'INSTITUTO_TECNICO'});page.next();
  expect(page.step()).toBe(1);expect(page.form.get('educationLevels')?.value).toEqual([]);
 });
 it('keeps the institution type scalar and displays the stored selection',()=>{
  const fixture=TestBed.createComponent(OrganizationRegisterPage);const page=fixture.componentInstance;
  page.form.patchValue({institutionType:'INSTITUTO_TECNICO'});fixture.detectChanges();
  const select=fixture.nativeElement.querySelector('select') as HTMLSelectElement;
  expect(select.value).toBe('INSTITUTO_TECNICO');
  select.value='UNIVERSIDAD';select.dispatchEvent(new Event('change'));
  expect(page.form.get('institutionType')?.value).toBe('UNIVERSIDAD');
 });
 it('offers document and position dropdowns and sends the selected document type',()=>{
  const fixture=TestBed.createComponent(OrganizationRegisterPage);const page=fixture.componentInstance;
  page.form.patchValue(values);page.step.set(3);fixture.detectChanges();
  const document=fixture.nativeElement.querySelector('#org-documentType') as HTMLSelectElement;
  expect(document.tagName).toBe('SELECT');expect(Array.from(document.options).map(o=>o.value)).toContain('PASAPORTE');
  expect(fixture.nativeElement.querySelector('#org-position').tagName).toBe('SELECT');
  document.value='PASAPORTE';document.dispatchEvent(new Event('change'));fixture.detectChanges();
  expect(toDetails(page.form).representative.documentType).toBe('PASAPORTE');
  expect(page.form.get('documentNumber')?.value).toBe(values.documentNumber);
 });
 it('uses country names and Bolivia departments, clearing the region on a country change',()=>{
  const fixture=TestBed.createComponent(OrganizationRegisterPage);const page=fixture.componentInstance;
  page.step.set(1);fixture.detectChanges();
  const country=fixture.nativeElement.querySelector('#org-country') as HTMLSelectElement;
  expect(Array.from(country.options).find(o=>o.value==='BO')?.text).toBe('Bolivia');
  country.value='BO';country.dispatchEvent(new Event('change'));fixture.detectChanges();
  const region=fixture.nativeElement.querySelector('#org-region') as HTMLSelectElement;
  expect(region.tagName).toBe('SELECT');expect(region.options.length).toBe(10);
  region.value='La Paz';region.dispatchEvent(new Event('change'));
  country.value='PE';country.dispatchEvent(new Event('change'));fixture.detectChanges();
  expect(page.form.get('region')?.value).toBe('');expect(page.form.get('region')?.invalid).toBeTrue();
  expect(fixture.nativeElement.querySelector('#org-region').tagName).toBe('INPUT');
 });
 it('preserves previously stored document types and job titles outside the suggestions',()=>{
  const fixture=TestBed.createComponent(OrganizationRegisterPage);const page=fixture.componentInstance;
  page.form.patchValue({...values,documentType:'RUN',position:'Coordinador académico'});page.step.set(3);fixture.detectChanges();
  expect(fixture.nativeElement.querySelector('#org-documentType').value).toBe('RUN');
  expect(fixture.nativeElement.querySelector('#org-position').value).toBe('Coordinador académico');
  expect(toDetails(page.form).representative.position).toBe('Coordinador académico');
 });
 it('allows every organization type to continue without legal identifiers or education levels',()=>{
  const fixture=TestBed.createComponent(OrganizationRegisterPage);const page=fixture.componentInstance;
  const institutionTypes=page.sections[0].fields.find(f=>f.key==='institutionType')!.options!;
  for(const type of institutionTypes){
   page.form.patchValue({...values,institutionType:type.value,taxId:'',educationLicense:'',educationLevels:[]});
   expect(page.form.valid).withContext(type.value).toBeTrue();
   expect(toDetails(page.form).taxId).toBeNull();expect(toDetails(page.form).educationLicense).toBeNull();
  }
  page.step.set(2);page.next();expect(page.step()).toBe(3);
 });
});
