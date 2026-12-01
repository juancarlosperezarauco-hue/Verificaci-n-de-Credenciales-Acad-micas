import { Component, inject } from '@angular/core';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';

@Component({
  imports: [RouterLink],
  template: `<section class="org-page max-w-xl py-16">
    <div class="org-card" role="alert">
      <h1 class="text-2xl font-bold">No pudimos conectar</h1>
      <p class="mt-4 text-slate-600">No se pudo comprobar el acceso en este momento. Revisa tu conexión y vuelve a intentarlo.</p>
      <button class="org-primary mt-6" type="button" (click)="retry()">Volver a intentar</button>
      <a routerLink="/" class="org-link ml-5">Ir a la página principal</a>
    </div>
  </section>`,
})
export class ConnectionErrorPage {
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  retry(): void {
    const destination = this.route.snapshot.queryParamMap.get('returnTo') ?? '/';
    void this.router.navigateByUrl(destination.startsWith('/') && !destination.startsWith('//')
      && !destination.startsWith('/connection-error') ? destination : '/');
  }
}
