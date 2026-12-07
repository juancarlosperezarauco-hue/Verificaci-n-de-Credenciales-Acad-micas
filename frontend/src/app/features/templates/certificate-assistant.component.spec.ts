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

  function upload(p: CertificateAssistantComponent) {
    const file = new File(['fictional DOCX bytes, parsed only by the server'], 'modelo.docx');
    p.sourceId = '__WORD_UPLOAD__';
    p.selectWord(file);
    const inspection = http.expectOne(base + '/word/inspect');
    expect(inspection.request.body.get('file')).toBe(file);
    inspection.flush({
      sourceHash: 'b'.repeat(64),
      filename: file.name,
      orientation: 'LANDSCAPE',
      font: 'SERIF',
      paragraphs: [
        { index: 0, text: 'CERTIFICADO' },
        { index: 1, text: 'Texto principal del taller' },
        { index: 2, text: 'Nombre del estudiante' },
      ],
    });
    return file;
  }
  it('inspects ordinary Word without saving or sending it to the provider until the user asks', async () => {
    const f = create(),
      p = f.componentInstance;
    const file = upload(p);
    expect(p.useSelectedText()).toBeFalse();
    expect(p.preserveFormat()).toBeTrue();
    expect(p.canSuggest()).toBeTrue();
    http.expectNone(base + '/word/save');
    http.expectNone(base + '/word/suggest');
    p.suggest();
    const req = http.expectOne(base + '/word/suggest');
    expect(req.request.body.get('file')).toBe(file);
    const input = JSON.parse(await (req.request.body.get('request') as Blob).text());
    expect(input.selection).toEqual({
      heading: 0,
      body: 1,
      studentName: 2,
      institutionName: null,
      issueDate: null,
    });
    expect(input.useSelectedText).toBeFalse();
    req.flush({
      draft,
      sourceHash: 'b'.repeat(64),
      selection: input.selection,
      preserveFormat: true,
    });
    p.preview();
    const preview = http.expectOne(base + '/word/preview');
    expect(preview.request.body.get('file')).toBe(file);
    preview.flush(new Blob(['%PDF-1.7 preview'], { type: 'application/pdf' }));
    await f.whenStable();
    expect(p.canSave()).toBeTrue();
    p.close();
    p.save();
    const saved = http.expectOne(base + '/word/save');
    expect(saved.request.body.get('file')).toBe(file);
    const payload = JSON.parse(await (saved.request.body.get('request') as Blob).text());
    expect(payload.sourceHash).toBe('b'.repeat(64));
    expect(payload.draft).toEqual(draft);
    saved.flush({ id: 'adapted-word', format: 'DOCX' });
    http.expectNone((r) => r.url.includes('/issue'));
  });
  it('blocks duplicate zones and clears an old proposal when the file or mapping changes', () => {
    const f = create(),
      p = f.componentInstance;
    upload(p);
    p.changeSelection({ ...p.selection(), body: 0 });
    expect(p.canSuggest()).toBeFalse();
    p.suggest();
    http.expectNone(base + '/word/suggest');
    p.changeSelection({ ...p.selection(), body: 1 });
    p.suggest();
    http
      .expectOne(base + '/word/suggest')
      .flush({ draft, sourceHash: 'b'.repeat(64), selection: p.selection(), preserveFormat: true });
    expect(p.proposal()).not.toBeNull();
    p.changeTextSharing(true);
    expect(p.proposal()).toBeNull();
    expect(p.canSave()).toBeFalse();
    p.selectWord(new File(['invalid'], 'wrong.pdf'));
    expect(p.wordFile()).toBeNull();
    expect(p.inspection()).toBeNull();
    expect(p.canSuggest()).toBeFalse();
    http.expectNone(base + '/word/inspect');
  });
  it('explains the missing course field and requires restoring it before reviewing', () => {
    const f = create(),
      p = f.componentInstance;
    p.suggest();
    http.expectOne(base + '/suggest').flush(draft);
    p.edit('bodyText', 'Texto escrito sin el campo del curso');
    p.preview();
    http.expectNone(base + '/preview');
    expect(p.proposalValid()).toBeFalse();
    p.restoreProgramMarker();
    expect(p.proposalValid()).toBeTrue();
    expect(p.proposal()?.bodyText).toContain('{{programName}}');
    expect(p.canSave()).toBeFalse();
  });
});
