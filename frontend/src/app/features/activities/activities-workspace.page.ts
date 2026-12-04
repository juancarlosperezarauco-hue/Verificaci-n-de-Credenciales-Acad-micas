import { Component, inject } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { OrganizationApi } from '../organization/organization.api';
@Component({
  imports: [RouterLink, RouterLinkActive, RouterOutlet],
  template: ` <div class="border-b border-slate-200 bg-white px-6 pt-5">
      <nav
        aria-label="Actividades y certificados"
        class="mx-auto flex max-w-7xl gap-2 overflow-x-auto pb-3"
      >
        @for (tab of tabs; track tab.path) {
          @if (can(tab.permissions)) {
            <a
              class="whitespace-nowrap rounded-lg px-4 py-2 text-sm font-semibold text-slate-600"
              [routerLink]="tab.path"
              routerLinkActive="bg-blue-50 text-blue-800"
              [routerLinkActiveOptions]="{ exact: true }"
              >{{ tab.label }}</a
            >
          }
        }
      </nav>
    </div>
    <router-outlet />`,
})
export class ActivitiesWorkspacePage {
  readonly access = inject(OrganizationApi);
  readonly tabs = [
    {
      label: 'Actividades',
      path: '/activities',
      permissions: ['ACADEMIC_VIEW', 'ACADEMIC_MANAGE', 'CREDENTIAL_VIEW', 'CREDENTIAL_CREATE'],
    },
    { label: 'Certificados', path: '/activities/documents', permissions: ['CREDENTIAL_VIEW'] },
    { label: 'Participantes', path: '/activities/participants', permissions: ['STUDENT_VIEW'] },
    { label: 'Diseños', path: '/activities/templates', permissions: ['TEMPLATE_VIEW'] },
    {
      label: 'Importar participantes',
      path: '/activities/imports',
      permissions: ['ACADEMIC_MANAGE'],
    },
    { label: 'Seguimiento académico', path: '/activities/records', permissions: ['ACADEMIC_VIEW'] },
  ];
  can(permissions: string[]) {
    return permissions.some((p) => this.access.can(p));
  }
}
