import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter, Router } from '@angular/router';
import { AuthService } from '../../core/auth.service';
import { AdministratorDirectory, parseActivationCode, PlatformAdministratorsApi } from '../../core/platform-administrators.api';
import { PlatformActivationPage } from './platform-activation.page';
import { PlatformAdministratorsPage } from './platform-administrators.page';
import { PlatformReadinessPage } from './platform-readiness.page';

describe('Platform administrator onboarding',()=>{
  const base='/api/auth/platform-invitations';const admin='/api/platform/security/administrators';
  const ticket={id:'00000000-0000-4000-8000-000000000025',activationToken:'A'.repeat(43),email:'reviewer@test.invalid',expiresAt:'2026-12-02T12:00:00Z'};
  const pending={name:'Revisor',email:ticket.email,status:'PENDING',expiresAt:ticket.expiresAt};
  const directory:AdministratorDirectory={content:[],number:0,size:10,totalElements:0,totalPages:0,eligibleReviewers:1,recoveryReady:false,canManage:false};
  let http:HttpTestingController;let auth:{save:jasmine.Spy};let navigate:jasmine.Spy;
  beforeEach(()=>{
    auth={save:jasmine.createSpy('save')};TestBed.configureTestingModule({providers:[provideRouter([]),provideHttpClient(),provideHttpClientTesting(),{provide:AuthService,useValue:auth}]});
    http=TestBed.inject(HttpTestingController);navigate=spyOn(TestBed.inject(Router),'navigate').and.resolveTo(true);
  });
  afterEach(()=>http.verify());
  it('accepts only a private UUID and token code, never including it in a URL',()=>{
    expect(parseActivationCode(ticket.id+'.'+ticket.activationToken)).toEqual({id:ticket.id,activationToken:ticket.activationToken});
    expect(parseActivationCode('https://example.com/?token='+ticket.activationToken)).toBeNull();
    TestBed.inject(PlatformAdministratorsApi).inspect(ticket).subscribe();const request=http.expectOne(base+'/inspect');
    expect(request.request.method).toBe('POST');expect(request.request.urlWithParams).not.toContain(ticket.activationToken);request.flush(pending);
  });
  function inspection(){const fixture=TestBed.createComponent(PlatformActivationPage);fixture.detectChanges();const page=fixture.componentInstance;
    page.ticketForm.controls.privateCode.setValue(ticket.id+'.'+ticket.activationToken);page.inspect();http.expectOne(base+'/inspect').flush(pending);fixture.detectChanges();return {fixture,page};}
  it('does not store a session until MFA is confirmed and recovery codes acknowledged',()=>{
    const {fixture,page}=inspection();expect(page.ticketForm.controls.privateCode.value).toBe('');
    page.setup.set({secret:'PRIVATE',otpauthUri:'test',expiresAt:ticket.expiresAt});page.ownerForm.setValue({password:'ChosenPassword123!',repeat:'',code:'123456'});page.confirm();
    const request=http.expectOne(base+'/confirm');expect(request.request.body).toEqual({id:ticket.id,activationToken:ticket.activationToken,password:'ChosenPassword123!',code:'123456'});
    const done={session:{token:'activated',tokenType:'Bearer',email:ticket.email,role:'SUPER_ADMIN',tenantId:null},recoveryCodes:['REC-private-backup']};request.flush(done);fixture.detectChanges();
    expect(auth.save).not.toHaveBeenCalled();expect(page.setup()).toBeNull();expect(page.ownerForm.controls.password.value).toBe('');expect(fixture.nativeElement.textContent).toContain('REC-private-backup');
    page.enter();expect(auth.save).toHaveBeenCalledOnceWith(done.session);expect(navigate).toHaveBeenCalledWith(['/superadmin/organizations']);expect(page.result()).toBeNull();
  });
  it('requires matching passwords and clears password and QR on navigation',()=>{
    const {fixture,page}=inspection();page.ownerForm.setValue({password:'ChosenPassword123!',repeat:'DifferentPassword!',code:''});page.prepare();http.expectNone(base+'/setup');expect(page.error()).toContain('coincidir');
    page.setup.set({secret:'PRIVATE',otpauthUri:'test',expiresAt:ticket.expiresAt});page.qr.set('data:image/png;base64,private');fixture.destroy();expect(page.setup()).toBeNull();expect(page.qr()).toBe('');expect(page.ownerForm.controls.password.value).toBe('');
  });
  it('shows expired invitations without a password or setup form',()=>{
    const fixture=TestBed.createComponent(PlatformActivationPage);fixture.detectChanges();const page=fixture.componentInstance;page.ticketForm.controls.privateCode.setValue(ticket.id+'.'+ticket.activationToken);page.inspect();
    http.expectOne(base+'/inspect').flush({...pending,status:'EXPIRED'});fixture.detectChanges();expect(fixture.nativeElement.querySelector('input[formcontrolname="password"]')).toBeNull();expect(fixture.nativeElement.textContent).toContain('venció');
  });
  it('does not allow management when the server reports missing MFA',()=>{
    const fixture=TestBed.createComponent(PlatformAdministratorsPage);fixture.detectChanges();http.expectOne(r=>r.url===admin).flush(directory);fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('activa MFA');expect(fixture.nativeElement.textContent).not.toContain('Crear invitación privada');
    const page=fixture.componentInstance;page.invitation.setValue({name:'Reviewer',email:ticket.email,identityConfirmed:true,password:'CurrentPassword123!',code:'123456'});page.invite();http.expectNone(admin+'/invitations');
  });
  it('requires an independent identity check and clears authorization after errors',()=>{
    const fixture=TestBed.createComponent(PlatformAdministratorsPage);fixture.detectChanges();http.expectOne(r=>r.url===admin).flush({...directory,canManage:true});const page=fixture.componentInstance;
    page.invitation.setValue({name:'Reviewer',email:ticket.email,identityConfirmed:false,password:'CurrentPassword123!',code:'123456'});page.invite();http.expectNone(admin+'/invitations');
    page.invitation.controls.identityConfirmed.setValue(true);page.invite();const request=http.expectOne(admin+'/invitations');expect(request.request.body.identityConfirmed).toBeTrue();request.flush({message:'Invalid authorization'},{status:401,statusText:'Unauthorized'});
    expect(page.invitation.controls.password.value).toBe('');expect(page.invitation.controls.code.value).toBe('');expect(page.ticket()).toBeNull();expect(auth.save).not.toHaveBeenCalled();
  });
  it('labels configured integrations as requiring a real test and does not call providers',()=>{
    const fixture=TestBed.createComponent(PlatformReadinessPage);fixture.detectChanges();http.expectOne('/api/platform/operations/readiness').flush({checkedAt:ticket.expiresAt,organizations:1,eligibleReviewers:1,pendingMail:0,failedMail:0,checks:[{id:'mail',title:'Correo',state:'CONFIGURED',detail:'SMTP configurado',actionPath:null}]});fixture.detectChanges();expect(fixture.nativeElement.textContent).toContain('Configurado; falta probar');expect(fixture.nativeElement.textContent).toContain('no envía correos');
  });
});
