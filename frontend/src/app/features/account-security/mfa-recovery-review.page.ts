import { Component, OnInit, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { finalize } from 'rxjs';
import { MfaRecoveryApi, RecoveryCase, RecoveryCases, recoveryLabels } from '../../core/mfa-recovery.api';
import { requestError } from '../organization/organization.api';

@Component({imports:[DatePipe,ReactiveFormsModule,RouterLink],template:`
<section class="org-page max-w-5xl"><p class="org-eyebrow">Superadministración</p><h1 class="org-title">Recuperación de accesos</h1>
<p class="org-description">Cada caso requiere dos revisores distintos con MFA. Comprueba la identidad por un canal independiente antes de decidir. Nunca solicites el código privado, la contraseña ni el QR del titular.</p>
<a class="org-link mt-4 inline-block" routerLink="/account/security">Configurar mi autenticador y revisar mis sesiones</a>
@if(error()){<p class="org-error mt-6" role="alert">{{error()}}</p>}@if(notice()){<p class="org-success mt-6" role="status">{{notice()}}</p>}
<div class="mt-6 flex items-center justify-between gap-4"><p>{{data()?.totalElements??0}} solicitudes</p><button class="org-secondary" [disabled]="busy()" (click)="load()">Actualizar</button></div>
@if(busy()){<p class="mt-5" role="status">Procesando…</p>}
@for(row of data()?.content??[];track row.id){<article class="org-card mt-5"><div class="flex flex-wrap justify-between gap-5"><div><h2 class="text-lg font-bold">{{row.name||row.email}}</h2><p class="mt-2 break-all text-sm text-slate-600">{{row.email}} · {{row.organization||'Administración de plataforma'}}</p><p class="mt-2 break-all font-mono text-xs text-slate-500">Solicitud {{row.id}}</p><p class="mt-2 text-sm text-slate-600">{{reasons[row.reason]||row.reason}} · {{row.createdAt|date:'dd/MM/yyyy HH:mm'}}</p></div><div><p class="org-badge">{{labels[row.status]}}</p><p class="mt-2 text-sm">{{row.approvals}} de 2 aprobaciones válidas</p><p class="mt-1 text-xs text-slate-500">Vence {{row.expiresAt|date:'dd/MM/yyyy HH:mm'}}</p></div></div>
@if(row.myDecision){<p class="org-info mt-4">Tu decisión: {{row.myDecision==='APPROVE'?'aprobada':'rechazada'}}.</p>}
@if(row.canReview){<button class="org-secondary mt-5" [disabled]="busy()" (click)="choose(row)">Revisar identidad y decidir</button>}
@if(selected()?.id===row.id){<form class="mt-6 space-y-4 border-t border-slate-200 pt-5" [formGroup]="form" (ngSubmit)="decide('APPROVE')"><label class="org-label">Cómo comprobaste la identidad<select class="org-input" formControlName="method"><option value="">Selecciona un método</option><option value="IN_PERSON">Comprobación presencial</option><option value="INSTITUTIONAL_CONTACT">Contacto institucional independiente</option></select></label><label class="flex items-start gap-3 text-sm"><input type="checkbox" formControlName="identityConfirmed" class="mt-1">Comprobé la identidad y la solicitud por un canal independiente.</label><label class="org-label">Mi contraseña de superadministración<input class="org-input" type="password" formControlName="password" autocomplete="current-password" maxlength="128"></label><div class="flex flex-wrap gap-3"><button class="org-primary" [disabled]="busy()||form.invalid">Aprobar recuperación</button><button type="button" class="org-secondary" [disabled]="busy()||form.controls.password.invalid" (click)="decide('REJECT')">Rechazar solicitud</button><button type="button" class="org-link" [disabled]="busy()" (click)="selected.set(null);form.reset()">Cerrar revisión</button></div></form>}
</article>} @empty{<p class="org-card mt-5">{{busy()?'Consultando solicitudes…':'No hay solicitudes en esta página.'}}</p>}
<nav aria-label="Páginas de recuperaciones" class="mt-6 flex items-center gap-4"><button class="org-secondary" [disabled]="busy()||page()===0" (click)="changePage(-1)">Anterior</button><span>Página {{page()+1}} de {{data()?.totalPages||1}}</span><button class="org-secondary" [disabled]="busy()||page()+1>=(data()?.totalPages??0)" (click)="changePage(1)">Siguiente</button></nav>
</section>`})
export class MfaRecoveryReviewPage implements OnInit {
  private readonly api=inject(MfaRecoveryApi);private readonly fb=inject(FormBuilder);
  readonly labels=recoveryLabels;readonly reasons:Record<string,string>={DEVICE_LOST:'Pérdida del autenticador',BACKUP_CODES_LOST:'Pérdida de respaldos',BOTH_LOST:'Sin autenticador ni respaldos'};
  readonly data=signal<RecoveryCases|null>(null);readonly page=signal(0);readonly busy=signal(false);readonly error=signal('');readonly notice=signal('');readonly selected=signal<RecoveryCase|null>(null);
  readonly form=this.fb.nonNullable.group({method:['',Validators.required],identityConfirmed:[false,Validators.requiredTrue],password:['',[Validators.required,Validators.maxLength(128)]]});
  ngOnInit(){this.load();}
  choose(row:RecoveryCase){if(!row.canReview||this.busy())return;this.form.reset();this.selected.set(row);this.error.set('');this.notice.set('');}
  load(){if(this.busy())return;this.busy.set(true);this.error.set('');this.api.cases(this.page()).pipe(finalize(()=>this.busy.set(false))).subscribe({next:data=>{this.data.set(data);this.selected.set(null);this.form.reset();},error:e=>this.error.set(requestError(e))});}
  changePage(delta:number){if(this.busy())return;this.page.update(p=>Math.max(0,p+delta));this.load();}
  decide(decision:'APPROVE'|'REJECT'){const row=this.selected();if(!row||!row.canReview||this.busy()||this.form.controls.password.invalid||(decision==='APPROVE'&&this.form.invalid))return;const value=this.form.getRawValue();this.busy.set(true);this.error.set('');this.api.review(row.id,decision,value.method,value.identityConfirmed,value.password).subscribe({next:()=>{this.form.reset();this.selected.set(null);this.busy.set(false);this.notice.set(decision==='APPROVE'?'Aprobación registrada. El titular aún debe confirmar su nuevo autenticador.':'Solicitud rechazada. El autenticador actual sigue activo.');this.load();},error:e=>{this.busy.set(false);this.form.controls.password.reset();this.error.set(e.status===403?'Necesitas ser superadministrador con MFA activo y una sesión verificada.':requestError(e));}});}
}
