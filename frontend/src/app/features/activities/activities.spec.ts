import { signal } from '@angular/core';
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
    expect(p.step()).toBe(5);
    http.expectNone('/api/credentials/c1/issue');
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
    p.templateVersionId = 'old-template';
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
