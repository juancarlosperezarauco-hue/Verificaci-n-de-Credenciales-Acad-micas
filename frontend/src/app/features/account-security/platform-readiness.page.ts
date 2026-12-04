import { Component, DestroyRef, OnInit, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { DatePipe } from '@angular/common';
import { HttpClient } from '@angular/common/http';
import { RouterLink } from '@angular/router';
import { finalize } from 'rxjs';
import { requestError } from '../organization/organization.api';

export interface PlatformReadiness {
  checkedAt:string;organizations:number;eligibleReviewers:number;pendingMail:number;failedMail:number;
  checks:{id:string;title:string;state:'READY'|'CONFIGURED'|'ATTENTION'|'EXTERNAL_PENDING';detail:string;actionPath:string|null}[];
}
@Component({imports:[RouterLink,DatePipe],template:`
<section class="org-page"><p class="org-eyebrow">Operación de la plataforma</p><div class="flex flex-wrap items-end justify-between gap-5"><div><h1 class="org-title">Preparación del sistema</h1><p class="org-description">Revisa la configuración y los pasos necesarios para el piloto.</p></div><button class="org-secondary" [disabled]="busy()" (click)="load()">{{busy()?'Actualizando…':'Actualizar'}}</button></div>
@if(error()){<p class="org-error mt-6" role="alert">{{error()}}</p>}
@if(report();as data){<p class="mt-6 text-sm text-slate-500">Consultado el {{data.checkedAt|date:'dd/MM/yyyy HH:mm'}} · {{data.organizations}} organizaciones</p><p class="org-info mt-4">Una integración configurada todavía necesita una prueba real. Esta consulta no envía correos, no publica transacciones y no certifica pruebas con personas.</p>
<a routerLink="/pilot/validation" class="org-primary mt-6 inline-flex">Realizar validación de los cinco puntos</a>
<div class="mt-7 grid gap-5 md:grid-cols-2">@for(check of data.checks;track check.id){<article class="org-card flex flex-col gap-4"><div class="flex flex-wrap items-center justify-between gap-3"><h2 class="text-lg font-bold">{{check.title}}</h2><span class="rounded-full px-3 py-1 text-xs font-semibold" [class.bg-emerald-50]="check.state==='READY'" [class.text-emerald-800]="check.state==='READY'" [class.bg-blue-50]="check.state==='CONFIGURED'" [class.text-blue-800]="check.state==='CONFIGURED'" [class.bg-amber-50]="check.state==='ATTENTION'||check.state==='EXTERNAL_PENDING'" [class.text-amber-900]="check.state==='ATTENTION'||check.state==='EXTERNAL_PENDING'">{{labels[check.state]}}</span></div><p class="text-sm leading-relaxed text-slate-600">{{check.detail}}</p>@if(check.actionPath){<a class="org-link mt-auto text-sm" [routerLink]="check.actionPath">Gestionar →</a>}</article>}</div>}
</section>`})
export class PlatformReadinessPage implements OnInit {
  private readonly http=inject(HttpClient);private readonly destroyRef=inject(DestroyRef);
  readonly report=signal<PlatformReadiness|null>(null);readonly busy=signal(false);readonly error=signal('');
  readonly labels={READY:'Comprobado',CONFIGURED:'Configurado; falta probar',ATTENTION:'Requiere atención',EXTERNAL_PENDING:'Requiere validación externa'};
  ngOnInit(){this.load();}
  load(){if(this.busy())return;this.busy.set(true);this.error.set('');this.http.get<PlatformReadiness>('/api/platform/operations/readiness').pipe(takeUntilDestroyed(this.destroyRef),finalize(()=>this.busy.set(false))).subscribe({next:report=>this.report.set(report),error:e=>this.error.set(requestError(e))});}
}
