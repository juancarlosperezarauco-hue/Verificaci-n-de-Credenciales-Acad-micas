import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { AuthService } from '../auth.service';
import { OrganizationApi } from '../../features/organization/organization.api';
import { AuthResponse } from '../models';
import { AccountContextComponent } from './account-context.component';

describe('Account context', () => {
  let account: AuthResponse;
  beforeEach(() => {
    account = {token:'test',tokenType:'Bearer',email:'test@example.test',role:'TENANT_ADMIN',
      tenantId:'institution-a',institutionName:'Institución A',institutionType:'UNIVERSIDAD'};
    TestBed.configureTestingModule({providers:[provideHttpClient(),
      {provide:AuthService,useValue:{current:()=>account}}]});
  });
  it('shows the institution and slug confirmed by the server', () => {
    const api = TestBed.inject(OrganizationApi);
    api.access.set({userId:'admin',tenantId:'institution-a',role:'TENANT_ADMIN',permissions:[],scope:'TENANT',
      tenant:{id:'institution-a',name:'Universidad A',slug:'universidad-a',institutionType:'UNIVERSIDAD',status:'ACTIVE'}});
    const fixture=TestBed.createComponent(AccountContextComponent);fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Administrador institucional');
    expect(fixture.nativeElement.textContent).toContain('universidad-a');
    expect(fixture.nativeElement.textContent).toContain('Activa');
  });
  it('does not display a context left over from a different institution', () => {
    TestBed.inject(OrganizationApi).access.set({userId:'other',tenantId:'institution-b',role:'TENANT_ADMIN',permissions:[],
      tenant:{id:'institution-b',name:'Institución B',slug:'privado-b',institutionType:'COLEGIO',status:'ACTIVE'}});
    const fixture=TestBed.createComponent(AccountContextComponent);fixture.detectChanges();
    expect(fixture.nativeElement.textContent).not.toContain('privado-b');
    expect(fixture.nativeElement.textContent).toContain('Institución A');
  });
  it('identifies the platform administrator without an institutional account', () => {
    account={...account,role:'SUPER_ADMIN',tenantId:null,institutionName:null,institutionType:null};
    const fixture=TestBed.createComponent(AccountContextComponent);fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Superadministrador de plataforma');
    expect(fixture.nativeElement.textContent).not.toContain('Código institucional');
  });
  it('identifies the global student account separately from internal workers', () => {
    account={...account,role:'STUDENT',tenantId:null,institutionName:null,institutionType:null};
    const fixture=TestBed.createComponent(AccountContextComponent);fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Una cuenta personal para todas tus instituciones');
    expect(fixture.nativeElement.textContent).not.toContain('Usuario interno');
  });
});
