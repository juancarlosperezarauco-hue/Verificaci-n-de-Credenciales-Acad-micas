import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { CredentialsPage } from './credentials.page';
import { OrganizationApi } from '../organization/organization.api';

describe('Institutional certificate tracking', () => {
  it('combines activity, status and student search while counters keep their activity scope', () => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: OrganizationApi, useValue: { can: (p: string) => p === 'CREDENTIAL_VIEW' } },
      ],
    });
    const http = TestBed.inject(HttpTestingController),
      f = TestBed.createComponent(CredentialsPage);
    f.detectChanges();
    http.expectOne('/api/credentials').flush([
      {
        id: 'a1',
        activityId: 'a',
        activityName: 'Taller A',
        holderName: 'María Pérez',
        title: 'Participación',
        status: 'DRAFT',
        deliveryMode: 'ATTACHED',
      },
      {
        id: 'a2',
        activityId: 'a',
        activityName: 'Taller A',
        holderName: 'Juan Pérez',
        title: 'Diploma',
        status: 'ISSUED',
        verificationCode: 'CRED-TEST-123',
        deliveryMode: 'GENERATED',
      },
      {
        id: 'b1',
        activityId: 'b',
        activityName: 'Curso B',
        holderName: 'Otra persona',
        title: 'Participación',
        status: 'DRAFT',
      },
    ]);
    const p = f.componentInstance;
    p.activityFilter.set('a');
    p.statusFilter = 'ISSUED';
    p.search = 'CRED-TEST';
    f.detectChanges();
    expect(p.visibleCredentials().map((c) => c.id)).toEqual(['a2']);
    expect(p.count('DRAFT')).toBe(1);
    expect(p.count('ISSUED')).toBe(1);
    expect(p.currentActivityName()).toBe('Taller A');
    expect(f.nativeElement.textContent).not.toContain('Otra persona');
    http.expectNone((r) => r.method !== 'GET');
    http.verify();
  });
});
