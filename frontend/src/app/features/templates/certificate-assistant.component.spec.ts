import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting, HttpTestingController } from '@angular/common/http/testing';
import { CertificateAssistantComponent, AssistantDraft } from './certificate-assistant.component';

describe('Institutional certificate assistant', () => {
  let http: HttpTestingController;
  const base = '/api/institution/templates/assistant';
  const draft: AssistantDraft = {
    sourceId: null,
    brandFingerprint: 'a'.repeat(64),
    credentialType: 'CERTIFICADO',
    name: 'Modelo institucional',
    heading: 'Certificado',
    bodyText: 'Por su participación en {{programName}}.',
    orientation: 'LANDSCAPE',
    font: 'SERIF',
  };
  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());
  function create(configured = true) {
    const f = TestBed.createComponent(CertificateAssistantComponent);
    f.componentRef.setInput('templates', []);
    f.detectChanges();
    http.expectOne(base + '/status').flush({ configured });
    return f;
  }
  it('explains unavailability and never fabricates a proposal without a configured provider', () => {
    const f = create(false);
    f.componentInstance.suggest();
    http.expectNone(base + '/suggest');
    expect(f.componentInstance.proposal()).toBeNull();
    f.detectChanges();
    expect(f.nativeElement.textContent).toContain('La IA no está disponible');
  });
  it('requires reviewing the PDF again after editing and saves only on an explicit action', async () => {
    const f = create(),
      p = f.componentInstance,
      changed = jasmine.createSpy();
    p.saved.subscribe(changed);
    p.suggest();
    const request = http.expectOne(base + '/suggest');
    expect(request.request.body.sourceId).toBeNull();
    expect(request.request.body.studentName).toBeUndefined();
    request.flush(draft);
    p.save();
    http.expectNone(base + '/save');
    p.preview();
    http
      .expectOne(base + '/preview')
      .flush(new Blob(['%PDF-1.7 mock preview'], { type: 'application/pdf' }));
    await f.whenStable();
    expect(p.canSave()).toBeTrue();
    p.close();
    p.edit('heading', 'Reconocimiento');
    expect(p.canSave()).toBeFalse();
    p.save();
    http.expectNone(base + '/save');
    p.preview();
    http
      .expectOne(base + '/preview')
      .flush(new Blob(['%PDF-1.7 mock revised preview'], { type: 'application/pdf' }));
    await f.whenStable();
    p.close();
    p.save();
    const saved = http.expectOne(base + '/save');
    expect(saved.request.body.heading).toBe('Reconocimiento');
    saved.flush({ id: 'new-model', format: 'DOCX' });
    expect(changed).toHaveBeenCalledWith(jasmine.objectContaining({ id: 'new-model' }));
    expect(p.proposal()).toBeNull();
    http.expectNone((r) => r.url.includes('/issue'));
  });
  it('adapts only the selected model and never embeds a non-PDF response', async () => {
    const f = create(),
      p = f.componentInstance;
    p.sourceId = 'owned-word';
    p.suggest();
    const req = http.expectOne(base + '/suggest');
    expect(req.request.body.sourceId).toBe('owned-word');
    req.flush({ ...draft, sourceId: 'owned-word' });
    p.preview();
    http
      .expectOne(base + '/preview')
      .flush(new Blob(['<html>error</html>'], { type: 'text/html' }));
    await f.whenStable();
    expect(p.previewSource()).toBeNull();
    expect(p.canSave()).toBeFalse();
  });
});
