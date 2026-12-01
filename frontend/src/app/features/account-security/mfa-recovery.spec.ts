import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter, Router } from '@angular/router';
import { MfaRecoveryApi, RecoveryCase, parseRecoveryCode } from '../../core/mfa-recovery.api';
import { AuthService } from '../../core/auth.service';
import { AccessLoginPage } from '../organization/access-login.page';
import { MfaRecoveryPage } from './mfa-recovery.page';
import { MfaRecoveryReviewPage } from './mfa-recovery-review.page';

describe('Assisted MFA recovery',()=>{
  const base='/api/auth/mfa/account-recovery';
  const ticket={id:'00000000-0000-4000-8000-000000000024',recoveryToken:'A'.repeat(43),expiresAt:'2026-12-02T12:00:00Z'};
  const approved={id:ticket.id,status:'APPROVED' as const,approvals:2,expiresAt:ticket.expiresAt};
  const row:RecoveryCase={...approved,status:'PENDING_REVIEW',approvals:0,userId:'owner',name:'Titular',email:'owner@test.invalid',organization:'Institución',role:'TENANT_ADMIN',reason:'BOTH_LOST',myDecision:null,canReview:true,createdAt:'2026-12-01T12:00:00Z'};
  let http:HttpTestingController;let api:MfaRecoveryApi;let auth:{save:jasmine.Spy;current:()=>null};let navigate:jasmine.Spy;
  beforeEach(()=>{
    auth={save:jasmine.createSpy('save'),current:()=>null};
    TestBed.configureTestingModule({providers:[provideRouter([]),provideHttpClient(),provideHttpClientTesting(),{provide:AuthService,useValue:auth}]});
    http=TestBed.inject(HttpTestingController);api=TestBed.inject(MfaRecoveryApi);api.clear();navigate=spyOn(TestBed.inject(Router),'navigate').and.resolveTo(true);
  });
  afterEach(()=>{api.clear();http.verify();});
  it('validates private resume codes and never builds a URL containing the secret',()=>{
    expect(parseRecoveryCode(ticket.id+'.'+ticket.recoveryToken)).toEqual({id:ticket.id,recoveryToken:ticket.recoveryToken});
    expect(parseRecoveryCode('https://other.test/'+ticket.id+'.'+ticket.recoveryToken)).toBeNull();
    expect(parseRecoveryCode(ticket.id+'.short')).toBeNull();
    api.status(ticket).subscribe();const request=http.expectOne(base+'/status');
    expect(request.request.method).toBe('POST');expect(request.request.body).toEqual({id:ticket.id,recoveryToken:ticket.recoveryToken});expect(request.request.urlWithParams).not.toContain(ticket.recoveryToken);request.flush(approved);
  });
  it('uses only the password-authenticated MFA challenge to open a case without saving an auth session',()=>{
    const page=TestBed.createComponent(AccessLoginPage).componentInstance;
    page.challenge.set({mfaRequired:true,challengeToken:'first-factor-challenge',expiresAt:ticket.expiresAt});
    page.beginRecovery();const request=http.expectOne(base+'/request');expect(request.request.body).toEqual({challengeToken:'first-factor-challenge',reason:'BOTH_LOST'});request.flush(ticket);
    expect(api.stored()).toEqual({id:ticket.id,recoveryToken:ticket.recoveryToken});expect(auth.save).not.toHaveBeenCalled();expect(navigate).toHaveBeenCalledWith(['/mfa/recovery']);expect(page.challenge()).toBeNull();
  });
  it('keeps the new session out of storage until the owner acknowledges the backup codes',()=>{
    api.save(ticket);const fixture=TestBed.createComponent(MfaRecoveryPage);fixture.detectChanges();const page=fixture.componentInstance;
    http.expectOne(base+'/status').flush(approved);fixture.detectChanges();
    page.setup.set({secret:'SECRETFORTEST',otpauthUri:'otpauth://totp/test',expiresAt:ticket.expiresAt});page.ownerForm.setValue({password:'OwnerPassword123!',code:'123456'});page.confirm();
    const response={session:{token:'renewed',tokenType:'Bearer',email:'owner@test.invalid',role:'TENANT_ADMIN',tenantId:'tenant'},recoveryCodes:['REC-example']};
    http.expectOne(base+'/confirm').flush(response);fixture.detectChanges();
    expect(auth.save).not.toHaveBeenCalled();expect(page.setup()).toBeNull();expect(page.ownerForm.controls.password.value).toBe('');expect(api.stored()).toBeNull();expect(fixture.nativeElement.textContent).toContain('REC-example');
    page.enter();expect(auth.save).toHaveBeenCalledOnceWith(response.session);http.expectOne('/api/access/me').flush({role:'TENANT_ADMIN',permissions:['ORGANIZATION_VIEW']});expect(navigate).toHaveBeenCalledWith(['/dashboard']);expect(page.result()).toBeNull();
  });
  it('clears the QR when a review becomes invalid and never polls automatically',()=>{
    api.save(ticket);const fixture=TestBed.createComponent(MfaRecoveryPage);fixture.detectChanges();const page=fixture.componentInstance;
    http.expectOne(base+'/status').flush(approved);page.setup.set({secret:'TEMPORARY',otpauthUri:'test',expiresAt:ticket.expiresAt});page.qr.set('data:image/png;base64,x');page.refresh();http.expectOne(base+'/status').flush({...approved,approvals:1});
    expect(page.setup()).toBeNull();expect(page.qr()).toBe('');expect(auth.save).not.toHaveBeenCalled();
  });
  it('does not show reviewer actions when the server forbids review',()=>{
    const fixture=TestBed.createComponent(MfaRecoveryReviewPage);fixture.detectChanges();http.expectOne(r=>r.url==='/api/platform/security/mfa-account-recovery').flush({content:[{...row,canReview:false}],number:0,size:10,totalElements:1,totalPages:1});fixture.detectChanges();
    expect(fixture.nativeElement.textContent).not.toContain('Revisar identidad y decidir');fixture.componentInstance.choose({...row,canReview:false});expect(fixture.componentInstance.selected()).toBeNull();
  });
  it('requires independent verification for approval and clears the reviewer password after an error',()=>{
    const fixture=TestBed.createComponent(MfaRecoveryReviewPage);fixture.detectChanges();http.expectOne(r=>r.url==='/api/platform/security/mfa-account-recovery').flush({content:[row],number:0,size:10,totalElements:1,totalPages:1});const page=fixture.componentInstance;page.choose(row);
    page.form.controls.password.setValue('ReviewerPassword123!');page.decide('APPROVE');http.expectNone('/api/platform/security/mfa-account-recovery/'+row.id+'/reviews');
    page.form.setValue({method:'IN_PERSON',identityConfirmed:true,password:'ReviewerPassword123!'});page.decide('APPROVE');const request=http.expectOne('/api/platform/security/mfa-account-recovery/'+row.id+'/reviews');expect(request.request.body.identityConfirmed).toBeTrue();request.flush({message:'Contraseña actual incorrecta.'},{status:401,statusText:'Unauthorized'});expect(page.form.controls.password.value).toBe('');expect(page.selected()?.id).toBe(row.id);
  });
});
