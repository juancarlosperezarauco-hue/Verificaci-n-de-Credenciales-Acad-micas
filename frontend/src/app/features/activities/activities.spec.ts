import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { ActivitiesPage } from './activities.page';
import { OrganizationApi } from '../organization/organization.api';
import { navigationFor } from '../../core/navigation/navigation.model';
describe('Unified activity preparation', () => {
  let http: HttpTestingController;
  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        {
          provide: OrganizationApi,
          useValue: {
            can: (p: string) =>
              ['CREDENTIAL_CREATE', 'CREDENTIAL_VIEW', 'STUDENT_VIEW'].includes(p),
          },
        },
      ],
    });
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());
  function create() {
    const f = TestBed.createComponent(ActivitiesPage);
    f.detectChanges();
    http
      .expectOne((r) => r.url === '/api/institution/activities')
      .flush({ items: [], total: 0, page: 0, size: 20 });
    http
      .expectOne('/api/students')
      .flush([{ id: 's1', fullName: 'María Pérez', documentNumber: '123', documentType: 'CI' }]);
    return f;
  }
  it('separates activity kind from document type and permits zero additional fields', () => {
    const f = create(),
      p = f.componentInstance;
    p.newActivity();
    p.name = 'Taller de informática';
    p.kind = 'Taller';
    p.create();
    const req = http.expectOne('/api/institution/activities');
    expect(req.request.body.kind).toBe('Taller');
    expect(req.request.body.credentialType).toBeUndefined();
    req.flush({ id: 'a1', name: p.name, kind: 'Taller', period: '2026', active: true });
    p.credentialType = 'RECONOCIMIENTO';
    p.selected.set(['s1']);
    p.prepare();
    const drafts = http.expectOne('/api/institution/activities/a1/drafts');
    expect(drafts.request.body.commonFields).toEqual([]);
    expect(drafts.request.body.recipients).toEqual([{ studentId: 's1', fields: [] }]);
    expect(drafts.request.body.credentialType).toBe('RECONOCIMIENTO');
    drafts.flush([{ id: 'c1' }]);
    http
      .expectOne('/api/credentials/c1/generate-document')
      .flush({ id: 'c1', documentHash: 'pdf-hash' });
    expect(p.step()).toBe(5);
    http.expectNone('/api/credentials/c1/issue');
  });
  it('offers exactly automatic generation or one finished attachment, with no guide or model requests', () => {
    const f = create(),
      p = f.componentInstance;
    p.current.set({ id: 'a1', name: 'Seminario', kind: 'Seminario', period: '2026', active: true });
    p.title = 'Seminario';
    p.selected.set(['s1']);
    p.step.set(3);
    f.detectChanges();
    const radios = f.nativeElement.querySelectorAll('input[type=radio]');
    expect(radios.length).toBe(2);
    expect(f.nativeElement.textContent).toContain('Generar certificado automáticamente');
    expect(f.nativeElement.textContent).toContain('Adjuntar certificado por estudiante');
    expect(f.nativeElement.querySelector('app-certificate-assistant')).toBeNull();
    expect(f.nativeElement.querySelector('.workflow-steps')).toBeNull();
    http.expectNone((r) => r.url.includes('/templates') || r.url.includes('/assistant'));
    p.common.set([{ label: 'Duración', value: '40 horas' }]);
    p.changeDeliveryMode('ATTACHED');
    expect(p.common()).toEqual([]);
    expect(p.document().templateVersionId).toBeNull();
    p.changeDeliveryMode('GENERATED');
    expect(p.canPrepare()).toBeTrue();
  });
  it('registers students before offering the delivery choices and restores a saved roster', () => {
    const f = create(),
      p = f.componentInstance;
    p.current.set({ id: 'a1', name: 'Congreso', kind: 'Congreso', period: '2026', active: true });
    p.title = 'Congreso';
    p.step.set(2);
    p.selected.set(['s1']);
    p.next();
    expect(p.step()).toBe(2);
    const enrolled = http.expectOne('/api/institution/activities/a1/participants');
    expect(enrolled.request.body).toEqual({ studentIds: ['s1'] });
    enrolled.flush([{ studentId: 's1', fields: [] }]);
    expect(p.step()).toBe(3);
    p.open(p.current()!);
    http.expectOne('/api/institution/activities/a1').flush({
      activity: p.current(),
      document: {
        credentialType: 'DIPLOMA',
        title: 'Congreso',
        templateVersionId: 'legacy-word',
        commonFields: [],
        deliveryMode: 'GENERATED',
      },
    });
    http
      .expectOne('/api/institution/activities/a1/participants')
      .flush([{ studentId: 's1', fields: [] }]);
    expect(p.step()).toBe(2);
    expect(p.selected()).toEqual(['s1']);
    expect(p.document().templateVersionId).toBeNull();
    expect(p.credentialType).toBe('DIPLOMA');
  });
  it('starts a separate operation for a different activity with otherwise identical documents', () => {
    const p = create().componentInstance;
    p.current.set({ id: 'a1', name: 'Curso', kind: 'Curso', period: '2026', active: true });
    p.title = 'Certificado';
    p.selected.set(['s1']);
    p.prepare();
    const first = http.expectOne('/api/institution/activities/a1/drafts');
    const key = first.request.body.operationKey;
    first.flush([]);
    p.current.set({ id: 'a2', name: 'Curso', kind: 'Curso', period: '2026', active: true });
    p.prepare();
    const second = http.expectOne('/api/institution/activities/a2/drafts');
    expect(second.request.body.operationKey).not.toBe(key);
    second.flush([]);
  });
  it('retains successful PDFs and leaves retryable drafts when automatic generation is limited', () => {
    const p = create().componentInstance;
    p.current.set({ id: 'a1', name: 'Seminario', kind: 'Seminario', period: '2026', active: true });
    p.title = 'Seminario';
    p.selected.set(['s1']);
    p.prepare();
    http
      .expectOne('/api/institution/activities/a1/drafts')
      .flush([{ id: 'c1' }, { id: 'c2' }, { id: 'c3' }]);
    http
      .expectOne('/api/credentials/c1/generate-document')
      .flush({ id: 'c1', documentHash: 'ready' });
    http
      .expectOne('/api/credentials/c2/generate-document')
      .flush(
        { message: 'Espera antes de continuar' },
        { status: 429, statusText: 'Too Many Requests' },
      );
    http.expectNone('/api/credentials/c3/generate-document');
    expect(p.preparedDocuments().length).toBe(3);
    expect(p.preparedDocuments()[0].documentHash).toBe('ready');
    expect(p.notice()).toContain('2 PDF no pudieron generarse');
    expect(p.step()).toBe(5);
  });
  it('keeps earlier editable steps but locks the prepared batch against accidental reconfiguration', () => {
    const p = create().componentInstance;
    p.current.set({ id: 'a1', name: 'Curso', kind: 'Curso', period: '2026', active: true });
    p.step.set(3);
    p.backToStudents();
    expect(p.step()).toBe(2);
    p.step.set(5);
    p.backToStudents();
    expect(p.step()).toBe(5);
  });
  it('reuses the operation key after a failed preparation and changes it when content changes', () => {
    const p = create().componentInstance;
    p.current.set({ id: 'a1', name: 'Curso', kind: 'Curso', period: '2026', active: true });
    p.title = 'Certificado';
    p.selected.set(['s1']);
    p.prepare();
    const one = http.expectOne('/api/institution/activities/a1/drafts'),
      key = one.request.body.operationKey;
    one.error(new ProgressEvent('error'));
    p.prepare();
    const two = http.expectOne('/api/institution/activities/a1/drafts');
    expect(two.request.body.operationKey).toBe(key);
    two.error(new ProgressEvent('error'));
    p.title = 'Diploma';
    p.prepare();
    const three = http.expectOne('/api/institution/activities/a1/drafts');
    expect(three.request.body.operationKey).not.toBe(key);
    three.flush([]);
  });
  it('keeps common and personal optional fields separate from the global account', () => {
    const p = create().componentInstance;
    p.current.set({ id: 'a1', name: 'Curso', kind: 'Curso', period: '2026', active: true });
    p.title = 'Constancia';
    p.common.set([{ label: 'Duración', value: '40 horas' }]);
    p.setFields('s1', [{ label: 'Sede', value: 'Central' }]);
    p.selected.set(['s1']);
    p.prepare();
    const r = http.expectOne('/api/institution/activities/a1/drafts');
    expect(r.request.body.recipients[0].fields).toEqual([{ label: 'Sede', value: 'Central' }]);
    http.expectNone((r) => r.url === '/api/me/profile');
    r.flush([]);
  });
  it('groups the institution workflow into one menu entry and preserves restricted views', () => {
    const model = navigationFor(
      'TENANT_ADMIN',
      ['CREDENTIAL_VIEW', 'STUDENT_VIEW', 'ACADEMIC_VIEW', 'TEMPLATE_VIEW'],
      false,
    );
    expect(model.primary.filter((i) => i.label === 'Actividades y certificados').length).toBe(1);
    expect(
      model.primary.some(
        (i) =>
          i.path === '/students' ||
          i.path === '/credentials' ||
          i.path === '/organization/academic',
      ),
    ).toBeFalse();
    expect(
      navigationFor('STAFF', ['TEMPLATE_VIEW'], false).primary.some(
        (i) => i.path === '/activities/templates',
      ),
    ).toBeTrue();
  });
  it('prepares one attachment slot per recipient without selecting a model or calling generation', () => {
    const f = create(),
      p = f.componentInstance;
    p.current.set({ id: 'a1', name: 'Taller', kind: 'Taller', period: '2026', active: true });
    p.title = 'Participación';
    p.common.set([{ label: 'Duración', value: '40 horas' }]);
    p.changeDeliveryMode('ATTACHED');
    p.selected.set(['s1']);
    p.prepare();
    const req = http.expectOne('/api/institution/activities/a1/drafts');
    expect(req.request.body.deliveryMode).toBe('ATTACHED');
    expect(req.request.body.templateVersionId).toBeNull();
    expect(req.request.body.commonFields).toEqual([]);
    req.flush([
      {
        id: 'c1',
        studentId: 's1',
        holderName: 'María Pérez',
        title: 'Participación',
        status: 'DRAFT',
        deliveryMode: 'ATTACHED',
      },
    ]);
    f.detectChanges();
    expect(f.nativeElement.textContent).toContain('Adjuntar un certificado por estudiante');
    expect(f.nativeElement.querySelectorAll('input[type=file]').length).toBe(1);
    http.expectNone((r) => r.url.includes('/preview') || r.url.includes('generate-document'));
  });
});
