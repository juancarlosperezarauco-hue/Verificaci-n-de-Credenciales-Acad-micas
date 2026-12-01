import { Component, inject } from '@angular/core';
import { ActivatedRoute } from '@angular/router';

@Component({
  selector: 'app-session-expired-notice',
  template: `@if (route.snapshot.queryParamMap.get('reason') === 'expired') {
    <p class="org-info mb-5" role="status">Tu sesión terminó. Inicia sesión nuevamente para continuar.</p>
  }`,
})
export class SessionExpiredNoticeComponent {
  readonly route = inject(ActivatedRoute);
}
