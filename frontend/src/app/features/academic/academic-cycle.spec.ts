import { By } from '@angular/platform-browser';
import { FinishedCertificatesComponent } from '../activities/finished-certificates.component';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { AuthService } from '../../core/auth.service';
import { Credential, PublicCredential } from '../../core/models';
import { OrganizationApi } from '../organization/organization.api';
import { StudentAcademicPage } from './student-academic.page';
import { AcademicRecord } from './academic.api';
import { RequestsPage } from '../workflow/requests.page';
import { CredentialRequest } from '../workflow/workflow.api';
import { CredentialsPage } from '../credentials/credentials.page';
import { VerifyPage } from '../verify/verify.page';
import { SigningPage } from '../templates/signing.page';
import { TemplatesPage } from '../templates/templates.page';
import { StoragePage } from '../templates/storage.page';
import { DocumentTemplate, SigningStatus } from '../templates/templates.api';
import { IdentityCenterPage } from '../identity-review/identity-center.page';
import { DisputesPage } from '../identity-review/disputes.page';
import { IdentityCase } from '../identity-review/identity-center.api';
import { navigationFor } from '../../core/navigation/navigation.model';
describe('Academic cycle and evidence privacy', () => {
  let http: HttpTestingController;
  const current = signal<{ role: string }>({ role: 'STUDENT' });
  const record: AcademicRecord = {
    id: 'record',
    tenantId: 'tenant',
    institutionName: 'Instituto',
    studentId: 'student',
    studentName: 'Estudiante',
    programId: 'program',
    programName: 'Curso',
    period: '2026',
    requirements: 'Constancia',
    registrationCode: 'MAT-1',
    status: 'ENROLLED',
    enrolledOn: '2026-01-01',
    completedOn: null,
    result: null,
    notes: null,
    createdAt: '2026-01-01T12:00:00Z',
  };
  const request: CredentialRequest = {
    id: 'request',
    tenantId: 'tenant',
    institutionName: 'Instituto',
    studentId: 'student',
    studentName: 'Estudiante',
    recordId: 'record',
    programName: 'Curso',
    credentialType: 'CERTIFICADO',
    title: 'Certificado',
    message: null,
    status: 'SUBMITTED',
    reviewerId: null,
    approverId: null,
    templateVersionId: null,
    sourceCredentialId: null,
    credentialId: null,
    profileChanged: false,
    createdAt: '2026-01-01T12:00:00Z',
    updatedAt: '2026-01-01T12:00:00Z',
    attachments: [],
    events: [],
  };
  const credential: Credential = {
    id: 'credential',
    studentId: 'student',
    holderName: 'Estudiante',
    credentialType: 'CERTIFICADO',
    title: 'Certificado',
    status: 'DRAFT',
    verificationCode: 'CRED-TEST',
    documentHash: 'hash',
    documentName: 'document.pdf',
    createdAt: '2026-01-01T12:00:00Z',
  };
  const publicCredential: PublicCredential = {
    ...credential,
    organization: 'Instituto',
    institutionType: 'INSTITUTO',
    issuerStatus: 'ACTIVE',
    signatureStatus: 'REGISTERED',
    testSignature: true,
  };
  const template: DocumentTemplate = {
    id: 'version-1',
    familyId: 'family',
    version: 1,
    name: 'Modelo',
    credentialType: 'CERTIFICADO',
    heading: 'Certificado',
    bodyText: 'Por {{documentTitle}}',
    orientation: 'LANDSCAPE',
    active: true,
  };
  const signer: SigningStatus = {
    configured: false,
    vaultAvailable: true,
    demoAvailable: true,
    required: false,
    testOnly: false,
    fingerprint: null,
    subject: null,
    expiresAt: null,
  };
  const dispute: IdentityCase = {
    id: 'case',
    studentId: 'student',
    country: 'BO',
    documentType: 'CI',
    documentNumber: 'TEST',
    reason: 'Conflicto de identidad de prueba',
    status: 'OPEN',
    resolution: null,
    documentsAvailable: true,
    createdAt: '2026-01-01T12:00:00Z',
    resolvedAt: null,
    events: [],
  };
  beforeEach(() => {
    current.set({ role: 'STUDENT' });
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: AuthService, useValue: { current } },
      ],
    });
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());
  function permissions(...permissions: string[]) {
    TestBed.inject(OrganizationApi).access.set({
      userId: 'worker',
      tenantId: 'tenant',
      role: 'CUSTOM',
      permissions,
    });
  }
  function input(file: File) {
    const el = document.createElement('input');
    Object.defineProperty(el, 'files', { value: [file] });
    return { target: el } as unknown as Event;
  }
  function ownRequests(row = request) {
    const f = TestBed.createComponent(RequestsPage);
    http.expectOne('/api/me/credential-requests').flush([row]);
    f.detectChanges();
    return f;
  }
  it('filters the student academic record by institution and period', () => {
    const f = TestBed.createComponent(StudentAcademicPage);
    http
      .expectOne('/api/me/academic-records')
      .flush([record, { ...record, id: 'r2', tenantId: 'other', period: '2025' }]);
    http.expectOne('/api/me/credentials').flush([]);
    const p = f.componentInstance;
    p.institution = 'tenant';
    expect(p.visible().length).toBe(1);
    p.period = '2025';
    expect(p.visible().length).toBe(0);
  });
  it('requires a correction reason and creates no duplicate after attachments fail', () => {
    const p = TestBed.createComponent(StudentAcademicPage).componentInstance;
    http.expectOne('/api/me/academic-records').flush([record]);
    http.expectOne('/api/me/credentials').flush([]);
    p.select(record);
    http.expectOne('/api/me/academic-records/record/templates').flush([]);
    p.mode.set('correction');
    p.submit();
    http.expectNone((r) => r.method === 'POST');
    p.mode.set('new');
    p.chooseFiles(input(new File(['x'], 'proof.pdf', { type: 'application/pdf' })));
    p.submit();
    http.expectOne('/api/me/credential-requests').flush(request);
    http
      .expectOne('/api/me/credential-requests/request/attachments')
      .flush({}, { status: 503, statusText: 'Offline' });
    expect(p.selected()).toBeNull();
    expect(p.error()).toContain('ya fue creada');
    p.submit();
    http.expectNone((r) => r.method === 'POST');
  });
  it('requires confirmation and an explanation before submitting an observation', () => {
    current.set({ role: 'CUSTOM' });
    permissions('REQUEST_VIEW', 'REQUEST_REVIEW');
    const p = TestBed.createComponent(RequestsPage).componentInstance;
    http
      .expectOne((r) => r.url === '/api/institution/credential-requests')
      .flush({ items: [request], total: 1, page: 0, size: 20 });
    p.execute(request);
    http.expectNone((r) => r.method === 'POST');
    p.ask('OBSERVE');
    p.execute(request);
    http.expectNone((r) => r.method === 'POST');
    p.reason = 'Adjunta el requisito pendiente.';
    p.execute(request);
    http
      .expectOne('/api/institution/credential-requests/request/actions')
      .flush({ ...request, status: 'OBSERVED' });
    expect(p.notice()).toContain('actualizado');
  });
  it('disables approval by the same person who reviewed, including an administrator', () => {
    current.set({ role: 'TENANT_ADMIN' });
    permissions('REQUEST_VIEW', 'REQUEST_APPROVE');
    const f = TestBed.createComponent(RequestsPage);
    http
      .expectOne((r) => r.url === '/api/institution/credential-requests')
      .flush({ items: [], total: 0, page: 0, size: 20 });
    f.componentInstance.open({ ...request, status: 'REVIEWED', reviewerId: 'worker' });
    http
      .expectOne('/api/institution/credential-requests/request')
      .flush({ ...request, status: 'REVIEWED', reviewerId: 'worker' });
    f.detectChanges();
    const buttons = Array.from(f.nativeElement.querySelectorAll('button')) as HTMLButtonElement[];
    expect(buttons.find((b) => b.textContent?.includes('Aprobar y crear'))?.disabled).toBeTrue();
    expect(f.nativeElement.textContent).toContain('distinto al revisor');
  });
  it('never reports success after a conflicting workflow decision', () => {
    const p = ownRequests({ ...request, status: 'OBSERVED' }).componentInstance;
    p.ask('RESUBMIT');
    p.execute(request);
    http
      .expectOne('/api/me/credential-requests/request/actions')
      .flush({}, { status: 409, statusText: 'Conflict' });
    expect(p.notice()).toBe('');
    expect(p.error()).toContain('Actualiza');
  });
  it('clears passwords and selected PKCS12 material after a failed import', () => {
    const p = TestBed.createComponent(SigningPage).componentInstance;
    http.expectOne('/api/institution/signing-key').flush(signer);
    p.file = new File(['test'], 'key.p12');
    p.password = 'private-test';
    p.upload();
    const req = http.expectOne('/api/institution/signing-key');
    expect(req.request.body.get('password')).toBe('private-test');
    req.flush({ message: 'Contraseña incorrecta' }, { status: 400, statusText: 'Bad request' });
    expect(p.password).toBe('');
    expect(p.file).toBeNull();
    expect(p.notice()).toBe('');
  });
  it('requires acknowledgment before creating a test signing certificate', () => {
    const p = TestBed.createComponent(SigningPage).componentInstance;
    http.expectOne('/api/institution/signing-key').flush(signer);
    p.demo();
    http.expectNone((r) => r.method === 'POST');
    p.acknowledged = true;
    p.demo();
    http
      .expectOne('/api/institution/signing-key/demo')
      .flush({ ...signer, configured: true, testOnly: true });
    expect(p.acknowledged).toBeFalse();
    expect(p.notice()).toContain('prueba');
  });
  it('editing a template creates a new version rather than overwriting it', () => {
    permissions('TEMPLATE_VIEW', 'TEMPLATE_MANAGE');
    const p = TestBed.createComponent(TemplatesPage).componentInstance;
    http.expectOne('/api/institution/templates').flush([template]);
    p.copy(template);
    p.form.controls.bodyText.setValue('Versión corregida');
    p.save();
    const req = http.expectOne('/api/institution/templates');
    expect(req.request.method).toBe('POST');
    expect(req.request.body.previousVersionId).toBe('version-1');
    req.flush({ ...template, id: 'version-2', version: 2 });
    http.expectOne('/api/institution/templates').flush([template]);
    expect(template.bodyText).toBe('Por {{documentTitle}}');
  });
  it('reuses the same issuance operation key after a network failure', () => {
    permissions('CREDENTIAL_VIEW', 'CREDENTIAL_ISSUE');
    const f = TestBed.createComponent(CredentialsPage);
    f.detectChanges();
    http.expectOne('/api/credentials').flush([credential]);
    f.detectChanges();
    const p = f.debugElement.query(By.directive(FinishedCertificatesComponent))
      .componentInstance as FinishedCertificatesComponent;
    p.reviewed.set({ credential: 'hash' });
    p.issue(credential);
    const first = http.expectOne('/api/credentials/credential/issue'),
      key = first.request.headers.get('Idempotency-Key');
    expect(key).toBeTruthy();
    first.error(new ProgressEvent('error'));
    p.issue(credential);
    const second = http.expectOne('/api/credentials/credential/issue');
    expect(second.request.headers.get('Idempotency-Key')).toBe(key);
    second.flush({ ...credential, status: 'ISSUED' });
    expect(f.componentInstance.credentials()[0].status).toBe('ISSUED');
  });
  it('does not issue without confirmed review or replace a PDF when regeneration is cancelled', () => {
    permissions('CREDENTIAL_VIEW', 'CREDENTIAL_CREATE', 'CREDENTIAL_ISSUE');
    const f = TestBed.createComponent(CredentialsPage);
    f.detectChanges();
    http.expectOne('/api/credentials').flush([credential]);
    f.detectChanges();
    spyOn(window, 'confirm').and.returnValue(false);
    const p = f.debugElement.query(By.directive(FinishedCertificatesComponent))
      .componentInstance as FinishedCertificatesComponent;
    p.issue(credential);
    p.generate(credential);
    http.expectNone((r) => r.method !== 'GET');
  });
  it('shows registry, file integrity and test signature as separate results', () => {
    const f = TestBed.createComponent(VerifyPage),
      p = f.componentInstance;
    p.lookup('CRED-TEST');
    http
      .expectOne('/api/public/credentials/CRED-TEST')
      .flush({ ...publicCredential, status: 'ISSUED' });
    f.detectChanges();
    expect(f.nativeElement.textContent).toContain('Sin comprobar');
    expect(f.nativeElement.textContent).toContain('PRUEBA');
    expect(f.nativeElement.textContent).not.toContain('Credencial válida');
    p.fileChanged(input(new File(['pdf'], 'received.pdf', { type: 'application/pdf' })));
    http
      .expectOne('/api/public/credentials/CRED-TEST/check-document')
      .flush({
        hashMatches: false,
        testSignature: true,
        registryStatus: 'ISSUED',
        issuerStatus: 'ACTIVE',
        signature: {
          status: 'INVALID',
          cryptographicValid: false,
          coversWholeDocument: false,
          signerMatches: false,
          certificateCurrentlyValid: true,
          fingerprint: null,
        },
      });
    f.detectChanges();
    expect(f.nativeElement.textContent).toContain('NO coincide');
    expect(p.signatureLabel()).toContain('no acredita');
  });
  it('cancels stale verification and file requests when a different code is consulted', () => {
    const p = TestBed.createComponent(VerifyPage).componentInstance;
    p.lookup('OLD');
    const old = http.expectOne('/api/public/credentials/OLD');
    p.lookup('NEW');
    expect(old.cancelled).toBeTrue();
    http
      .expectOne('/api/public/credentials/NEW')
      .flush({ ...publicCredential, verificationCode: 'NEW' });
    p.fileChanged(input(new File(['pdf'], 'received.pdf')));
    const file = http.expectOne('/api/public/credentials/NEW/check-document');
    p.lookup('OTHER');
    expect(file.cancelled).toBeTrue();
    http.expectOne('/api/public/credentials/OTHER').flush(publicCredential);
    expect(p.check()).toBeNull();
  });
  it('removes the previous credential and cancels file checks as soon as the code is edited', () => {
    const f = TestBed.createComponent(VerifyPage), p = f.componentInstance;
    p.lookup('CRED-TEST');
    http.expectOne('/api/public/credentials/CRED-TEST').flush(publicCredential);
    p.fileChanged(input(new File(['pdf'], 'received.pdf')));
    const pendingFile = http.expectOne('/api/public/credentials/CRED-TEST/check-document');
    p.code.setValue('not-a-credential');
    f.detectChanges();
    expect(pendingFile.cancelled).toBeTrue();
    expect(p.result()).toBeNull();
    expect(p.check()).toBeNull();
    expect(p.checking()).toBeFalse();
    expect(f.nativeElement.querySelector('article')).toBeNull();
    http.expectNone((r) => r.method === 'GET');
  });
  it('does not let an unfinished lookup restore a result after editing the code', () => {
    const p = TestBed.createComponent(VerifyPage).componentInstance;
    p.lookup('OLD');
    const pending = http.expectOne('/api/public/credentials/OLD');
    p.code.setValue('NEW');
    expect(pending.cancelled).toBeTrue();
    expect(p.loading()).toBeFalse();
    expect(p.result()).toBeNull();
    expect(p.error()).toBe('');
  });
  it('rejects oversized public PDFs before upload', () => {
    const p = TestBed.createComponent(VerifyPage).componentInstance;
    p.result.set(publicCredential);
    p.fileChanged(input(new File([new Uint8Array(10 * 1024 * 1024 + 1)], 'huge.pdf')));
    http.expectNone((r) => r.method === 'POST');
    expect(p.checkError()).toContain('10 MiB');
  });
  it('does not load a nonexistent avatar and revokes private blob URLs on destroy', () => {
    const f = TestBed.createComponent(IdentityCenterPage);
    http.expectOne('/api/me/identity-disputes').flush([]);
    http.expectOne('/api/me/avatar/status').flush({ present: false });
    http.expectNone('/api/me/avatar');
    spyOn(URL, 'createObjectURL').and.returnValue('blob:test-private');
    const revoke = spyOn(URL, 'revokeObjectURL');
    f.componentInstance.loadAvatar();
    http.expectOne('/api/me/avatar/status').flush({ present: true });
    http.expectOne('/api/me/avatar').flush(new Blob(['image']));
    f.destroy();
    expect(revoke).toHaveBeenCalledWith('blob:test-private');
  });
  it('requires consent before sending private dispute evidence', () => {
    const p = TestBed.createComponent(IdentityCenterPage).componentInstance;
    http.expectOne('/api/me/identity-disputes').flush([]);
    http.expectOne('/api/me/avatar/status').flush({ present: false });
    p.form.patchValue({
      country: 'BO',
      documentType: 'CI',
      documentNumber: 'TEST',
      reason: 'Necesito revisión del documento indicado.',
    });
    p.front = new File(['x'], 'f.png', { type: 'image/png' });
    p.back = p.front;
    p.create();
    http.expectNone((r) => r.method === 'POST');
    p.form.controls.accepted.setValue(true);
    p.create();
    const req = http.expectOne('/api/me/identity-disputes');
    expect(req.request.body.get('documentNumber')).toBe('TEST');
    req.flush(dispute);
    http.expectOne('/api/me/identity-disputes').flush([dispute]);
    expect(p.front).toBeNull();
    expect(p.form.controls.accepted.value).toBeFalse();
  });
  it('requires an explicit human check and completed corrected profile for a dispute resolution', () => {
    const p = TestBed.createComponent(DisputesPage).componentInstance;
    http
      .expectOne((r) => r.url === '/api/platform/identity-disputes')
      .flush({ items: [dispute], total: 1, page: 0, size: 20 });
    p.select(dispute);
    p.form.patchValue({
      action: 'CORRECT_PROFILE',
      reason: 'Se comprobó la evidencia.',
      fullName: 'Persona',
      department: 'La Paz',
      dateOfBirth: '2000-01-01',
    });
    expect(p.canResolve()).toBeFalse();
    p.evidenceReviewed = true;
    expect(p.canResolve()).toBeTrue();
    p.resolve(dispute);
    http.expectNone((r) => r.method === 'POST');
    p.confirming.set(true);
    p.resolve(dispute);
    http
      .expectOne('/api/platform/identity-disputes/case/resolution')
      .flush({ ...dispute, status: 'RESOLVED' });
    http
      .expectOne((r) => r.url === '/api/platform/identity-disputes')
      .flush({ items: [], total: 0, page: 0, size: 20 });
  });
  it('requires confirmation for evidence retirement and reports cleanup failures separately', () => {
    const p = TestBed.createComponent(StoragePage).componentInstance;
    http.expectOne('/api/platform/storage/maintenance').flush({ encryptionConfigured: true });
    p.run();
    http.expectNone((r) => r.method === 'POST');
    p.ask('cleanup');
    p.run();
    http.expectOne('/api/platform/storage/maintenance/cleanup').flush({ removed: 1, failures: 2 });
    http.expectOne('/api/platform/storage/maintenance').flush({ encryptionConfigured: true });
    expect(p.notice()).toContain('Eliminados: 1');
    expect(p.notice()).toContain('reintento: 2');
  });
  it('keeps new modules restricted by role and permission in the left navigation', () => {
    expect(
      navigationFor('CUSTOM', ['REQUEST_VIEW'], false).primary.some(
        (x) => x.path === '/organization/requests',
      ),
    ).toBeTrue();
    expect(
      navigationFor('CUSTOM', [], false).organization.some(
        (x) => x.path === '/organization/signing',
      ),
    ).toBeFalse();
    expect(
      navigationFor('STUDENT', [], false).primary.some((x) => x.path === '/student/academic'),
    ).toBeTrue();
    expect(
      navigationFor('SUPER_ADMIN', [], false).organization.some(
        (x) => x.path === '/superadmin/storage',
      ),
    ).toBeTrue();
    expect(
      navigationFor('CUSTOM', ['REQUEST_VIEW'], true).primary.some(
        (x) => x.path === '/organization/requests',
      ),
    ).toBeFalse();
  });
});
