import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { CredentialEvidenceComponent } from './credential-evidence.component';
import { OrganizationApi } from '../organization/organization.api';
import { Credential } from '../../core/models';

describe('Credential evidence', () => {
  let http: HttpTestingController;
  const status = {
    blockchain: true,
    ipfs: false,
    portable: false,
    institutionalSource: false,
    redis: false,
    statisticalAnalysis: false,
  };
  const pending = {
    anchor: { state: 'PENDING', transactionHash: null, chainId: null },
    archive: { archived: false },
  };
  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [CredentialEvidenceComponent],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        {
          provide: OrganizationApi,
          useValue: {
            can: (permission: string) =>
              permission === 'CREDENTIAL_VIEW' ||
              permission === 'CREDENTIAL_CREATE' ||
              permission === 'CREDENTIAL_ISSUE',
          },
        },
      ],
    });
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());
  function fixture() {
    const f = TestBed.createComponent(CredentialEvidenceComponent);
    f.componentRef.setInput('credential', {
      id: 'credential-demo',
      status: 'ISSUED',
    } as Credential);
    f.detectChanges();
    return f;
  }
  it('does not add network work to the issuance screen until opened and never calls a pending anchor confirmed', () => {
    const f = fixture();
    http.expectNone('/api/integrations/status');
    f.componentInstance.toggle();
    http.expectOne('/api/integrations/status').flush(status);
    http.expectOne('/api/credentials/credential-demo/evidence').flush(pending);
    f.detectChanges();
    expect(f.nativeElement.textContent).toContain('En espera de confirmación');
    expect(f.nativeElement.textContent).not.toContain('Descargar credencial portable');
    expect(f.nativeElement.textContent).not.toContain('Archivar PDF cifrado');
    f.componentInstance.load();
    http.expectOne('/api/integrations/status').flush(status);
    http
      .expectOne('/api/credentials/credential-demo/evidence')
      .flush({
        anchor: { state: 'CONFIRMED', transactionHash: '0xDEMO', chainId: 31337 },
        archive: { archived: false },
      });
    f.detectChanges();
    expect(f.nativeElement.textContent).toContain('Confirmado en la cadena configurada');
    expect(f.nativeElement.textContent).toContain('0xDEMO');
  });
  it('retains the previous evidence when an integration fails and permits a later retry', () => {
    const f = fixture();
    f.componentInstance.toggle();
    http.expectOne('/api/integrations/status').flush(status);
    http.expectOne('/api/credentials/credential-demo/evidence').flush(pending);
    f.componentInstance.command('anchor');
    http
      .expectOne('/api/credentials/credential-demo/anchor')
      .flush({ message: 'No disponible' }, { status: 503, statusText: 'Unavailable' });
    expect(f.componentInstance.busy()).toBeFalse();
    expect(f.componentInstance.evidence()?.anchor.state).toBe('PENDING');
    expect(f.componentInstance.error()).toBeTruthy();
    f.componentInstance.command('anchor');
    http
      .expectOne('/api/credentials/credential-demo/anchor')
      .flush({ state: 'PENDING', transactionHash: null, chainId: null });
    expect(f.componentInstance.busy()).toBeFalse();
  });
  it('shows academic warnings as review assistance, without claiming absence of fraud', () => {
    const f = fixture();
    f.componentInstance.toggle();
    http.expectOne('/api/integrations/status').flush(status);
    http.expectOne('/api/credentials/credential-demo/evidence').flush(pending);
    f.componentInstance.check();
    const req = http.expectOne('/api/credentials/credential-demo/academic-check');
    expect(req.request.body.requiredPrerequisites).toEqual([]);
    req.flush({
      alerts: [{ code: 'NO_ACADEMIC_RECORD', detail: 'Falta el expediente vinculado' }],
      statisticalModelState: 'NOT_CONFIGURED',
    });
    f.detectChanges();
    expect(f.nativeElement.textContent).toContain('Falta el expediente vinculado');
    expect(f.nativeElement.textContent).toContain('No acredita ausencia de fraude');
  });
});
