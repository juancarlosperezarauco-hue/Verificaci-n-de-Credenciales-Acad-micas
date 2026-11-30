import { Component, computed, inject } from '@angular/core';
import { AuthService } from '../auth.service';
import { OrganizationApi } from '../../features/organization/organization.api';
import { ACCOUNT_TYPE_LABELS, STATUS_LABELS } from '../../features/organization/organization.models';

@Component({
  selector: 'app-account-context',
  template: `
    @if (auth.current(); as account) {
      <aside aria-label="Contexto de mi cuenta" class="context">
        <p class="type">{{ types[account.role] || 'Mi cuenta' }}</p>
        @if (tenant(); as institution) {
          <strong>{{ institution.name }}</strong>
          <p class="code">Código institucional: <span>{{ institution.slug }}</span></p>
          <p class="state">{{ states[institution.status] }}</p>
        } @else if (account.role === 'SUPER_ADMIN') {
          <strong>Administración de la plataforma</strong>
          <p>Gestiona las instituciones y sus estados de acceso.</p>
        } @else if (account.role === 'STUDENT') {
          <strong>Mi identidad académica</strong>
          <p>Una cuenta personal para todas tus instituciones.</p>
        } @else {
          <strong>{{ account.institutionName || 'Espacio institucional' }}</strong>
          <p>Cuenta vinculada a una sola institución.</p>
        }
      </aside>
    }
  `,
  styles: `
    :host { display: block; }
    .context { margin: 4px 10px 14px; padding: 14px; border: 1px solid #dbeafe;
      border-radius: 12px; background: #f8fbff; overflow-wrap: anywhere; color: #475569; }
    p { margin: 6px 0 0; font-size: .75rem; line-height: 1.5; }
    .type { margin: 0 0 7px; font-weight: 650; color: #1d4ed8; }
    strong { font-size: .875rem; line-height: 1.4; color: #0f172a; }
    .code span { font-weight: 600; } .state { color: #334155; }
  `,
})
export class AccountContextComponent {
  readonly auth = inject(AuthService);
  private readonly access = inject(OrganizationApi);
  readonly types = ACCOUNT_TYPE_LABELS;
  readonly states = STATUS_LABELS;
  readonly tenant = computed(() => {
    const account = this.auth.current();
    const context = this.access.access();
    return account && account.tenantId && context?.tenantId === account.tenantId &&
      context.role === account.role && context.tenant?.id === account.tenantId
      ? context.tenant : null;
  });
}
