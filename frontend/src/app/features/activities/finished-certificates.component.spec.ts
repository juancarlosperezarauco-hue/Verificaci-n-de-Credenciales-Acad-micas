import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { FinishedCertificatesComponent } from './finished-certificates.component';
import { OrganizationApi } from '../organization/organization.api';
import { Credential } from '../../core/models';
describe('Finished certificate upload per student', () => {
  let http: HttpTestingController;
  let writable: boolean;
  const documents: Credential[] = [
    {
      id: 'c1',
      studentId: 's1',
      holderName: 'María Pérez',
      credentialType: 'CERTIFICADO',
      title: 'Taller de ensayo',
      status: 'DRAFT',
      verificationCode: '',
      createdAt: '2026-12-04T12:00:00Z',
      deliveryMode: 'ATTACHED',
    },
    {
      id: 'c2',
      studentId: 's2',
      holderName: 'Juan Pérez',
      credentialType: 'CERTIFICADO',
      title: 'Taller de ensayo',
      status: 'DRAFT',
      verificationCode: '',
      createdAt: '2026-12-04T12:00:00Z',
      deliveryMode: 'ATTACHED',
    },
  ];
  beforeEach(() => {
    writable = true;
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        {
          provide: OrganizationApi,
          useValue: {
            can: (permission: string) =>
              permission === 'CREDENTIAL_VIEW' || (writable && permission === 'CREDENTIAL_CREATE'),
          },
        },
      ],
    });
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());
  function create() {
    const f = TestBed.createComponent(FinishedCertificatesComponent);
    f.componentRef.setInput('documents', documents);
    f.detectChanges();
    return f;
  }
  function event(file: File) {
    return { target: { files: [file], value: 'selected' } } as unknown as Event;
  }
  it('uploads each selected PDF to its exact recipient and never generates or issues automatically', () => {
    const f = create(),
      p = f.componentInstance,
      changed = jasmine.createSpy();
    p.updated.subscribe(changed);
    const first = new File(['%PDF-1.7 first student'], 'maria.pdf', { type: 'application/pdf' });
    p.selectFile(documents[0], event(first));
    const req = http.expectOne('/api/credentials/c1/document');
    expect((req.request.body as FormData).get('file')).toBe(first);
    req.flush({ ...documents[0], documentName: 'maria.pdf', documentHash: 'hash-one' });
    expect(changed).toHaveBeenCalledWith(
      jasmine.objectContaining({ id: 'c1', studentId: 's1', documentName: 'maria.pdf' }),
    );
    const second = new File(['%PDF-1.7 second student'], 'juan.pdf', { type: 'application/pdf' });
    p.selectFile(documents[1], event(second));
    const next = http.expectOne('/api/credentials/c2/document');
    expect((next.request.body as FormData).get('file')).toBe(second);
    next.flush({ ...documents[1], documentName: 'juan.pdf', documentHash: 'hash-two' });
    http.expectNone((r) => r.url.includes('generate-document') || r.url.includes('/issue'));
    expect(f.nativeElement.querySelectorAll('input[type=file]').length).toBe(2);
  });
  it('retries a failed upload on the same credential without duplicating the batch', () => {
    const p = create().componentInstance,
      file = new File(['%PDF-1.7 retry'], 'certificado.pdf', { type: 'application/pdf' });
    p.selectFile(documents[0], event(file));
    http.expectOne('/api/credentials/c1/document').error(new ProgressEvent('error'));
    expect(p.errors()['c1']).toBeTruthy();
    expect(p.canRetry('c1')).toBeTrue();
    p.retry(documents[0]);
    const req = http.expectOne('/api/credentials/c1/document');
    expect((req.request.body as FormData).get('file')).toBe(file);
    req.flush({ ...documents[0], documentName: file.name, documentHash: 'hash' });
    expect(p.errors()['c1']).toBeUndefined();
    expect(p.canRetry('c1')).toBeFalse();
    http.expectNone((r) => r.url.includes('/drafts'));
  });
  it('does not upload unsupported files and hides upload controls from view-only users', () => {
    const f = create(),
      p = f.componentInstance;
    p.selectFile(documents[0], event(new File(['not a Word model'], 'modelo.docx')));
    expect(p.errors()['c1']).toContain('PDF');
    http.expectNone((r) => r.method === 'POST');
    writable = false;
    f.detectChanges();
    expect(f.nativeElement.querySelector('input[type=file]')).toBeNull();
    p.selectFile(documents[0], event(new File(['%PDF-1.7 fixture'], 'certificado.pdf')));
    http.expectNone((r) => r.method === 'POST');
  });
  it('never embeds an HTML response in the PDF preview', async () => {
    const f = create(),
      p = f.componentInstance;
    const createUrl = spyOn(URL, 'createObjectURL');
    p.preview({ ...documents[0], documentHash: 'hash', documentName: 'certificado.pdf' });
    http
      .expectOne('/api/credentials/c1/document')
      .flush(new Blob(['<html>error</html>'], { type: 'text/html' }));
    await f.whenStable();
    expect(createUrl).not.toHaveBeenCalled();
    expect(p.previewSource()).toBeNull();
  });
});
