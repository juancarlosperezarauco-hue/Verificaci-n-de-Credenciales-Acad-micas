import { Component, DestroyRef, OnDestroy, OnInit, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { DatePipe } from '@angular/common';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { Observable, finalize } from 'rxjs';
import { AdministratorDirectory, AdministratorInvitation, PlatformAdministrator, PlatformAdministratorsApi } from '../../core/platform-administrators.api';
import { requestError } from '../organization/organization.api';

@Component({imports:[ReactiveFormsModule,RouterLink,DatePipe],template:`
<section class="org-page"><p class="org-eyebrow">Seguridad de la plataforma</p><h1 class="org-title">Superadministradores</h1>
<p class="org-description">Administra las personas que supervisan organizaciones y revisan recuperaciones de acceso.</p>
@if(error()){<p class="org-error mt-6" role="alert">{{error()}}</p>}
@if(directory();as data){
<div class="org-info mt-6" role="status"><strong>{{data.eligibleReviewers}} revisores activos con MFA</strong><p class="mt-2">{{data.recoveryReady?'Hay suficientes revisores para que dos personas revisen la recuperación de otra cuenta.':'Se necesitan al menos tres superadministradores con MFA para recuperar también el acceso de un revisor.'}}</p></div>
@if(!data.canManage){<p class="org-card mt-5">Para administrar accesos, <a class="org-link" routerLink="/account/security">activa MFA en tu cuenta</a> e ingresa con el segundo factor.</p>}
<div class="org-card mt-6 overflow-x-auto"><h2 class="mb-5 text-xl font-bold">Cuentas globales</h2>
<table class="w-full text-left text-sm"><thead><tr class="border-b border-slate-200"><th class="p-3">Persona</th><th class="p-3">Acceso</th><th class="p-3">Autenticador</th><th class="p-3">Acciones</th></tr></thead>
<tbody>@for(person of data.content;track person.id){<tr class="border-b border-slate-100"><td class="p-3"><strong>{{person.name||'Sin nombre'}}</strong><p class="mt-1 text-slate-600">{{person.email}}</p>@if(person.current){<span class="org-badge mt-2">Tu cuenta</span>}</td>
<td class="p-3">{{person.active?'Activo':person.invitationStatus&&person.invitationStatus!=='ACCEPTED'?invitationLabels[person.invitationStatus]:'Desactivado'}}@if(person.invitationStatus==='PENDING'){<p class="mt-1 text-xs text-slate-500">Vence {{person.invitationExpiresAt|date:'dd/MM/yyyy HH:mm'}}</p>}</td>
<td class="p-3">{{person.mfaEnabled?'Activado':'Pendiente'}}</td><td class="p-3">
@if(!person.current&&data.canManage){
@if(person.invitationStatus==='PENDING'){<button class="org-link" [disabled]="busy()" (click)="select(person,'revoke')">Revocar invitación</button>}
@else if(!person.invitationStatus||person.invitationStatus==='ACCEPTED'){<button class="org-link" [disabled]="busy()" (click)="select(person,'status')">{{person.active?'Desactivar':'Reactivar'}}</button>}
}</td></tr>}</tbody></table>
<div class="mt-5 flex flex-wrap items-center justify-between gap-4"><span>{{data.totalElements}} cuentas · Página {{data.number+1}} de {{data.totalPages||1}}</span><div class="flex gap-4"><button class="org-secondary" [disabled]="busy()||data.number===0" (click)="load(data.number-1)">Anterior</button><button class="org-secondary" [disabled]="busy()||data.number+1>=data.totalPages" (click)="load(data.number+1)">Siguiente</button></div></div></div>
@if(data.canManage){
@if(selected();as selection){<form class="org-card mt-6 space-y-5" [formGroup]="authorization" (ngSubmit)="apply()"><h2 class="text-xl font-bold">{{selection.action==='revoke'?'Revocar invitación':selection.person.active?'Desactivar acceso':'Reactivar acceso'}}</h2><p>{{selection.person.email}}</p><p class="text-sm text-slate-600">Desactivar una cuenta cierra sus sesiones. La operación requiere tu contraseña y un código nuevo de tu autenticador.</p>
<label class="org-label">Tu contraseña actual<input class="org-input" type="password" autocomplete="current-password" formControlName="password" maxlength="128"></label><label class="org-label">Código nuevo de tu autenticador<input class="org-input" inputmode="numeric" autocomplete="one-time-code" formControlName="code" maxlength="6"></label>
<div class="flex gap-4"><button class="org-primary" [disabled]="busy()||authorization.invalid">Confirmar</button><button type="button" class="org-secondary" [disabled]="busy()" (click)="cancel()">Cancelar</button></div></form>}
<form class="org-card mt-6 space-y-5" [formGroup]="invitation" (ngSubmit)="invite()"><h2 class="text-xl font-bold">Invitar superadministrador</h2><p class="text-sm text-slate-600">La persona elegirá su contraseña y vinculará su autenticador antes de tener acceso. Para renovar una invitación vencida o revocada, usa el mismo correo.</p>
<div class="grid gap-5 sm:grid-cols-2"><label class="org-label">Nombre completo<input class="org-input" formControlName="name" autocomplete="name" maxlength="180"></label><label class="org-label">Correo electrónico<input class="org-input" type="email" formControlName="email" autocomplete="email" maxlength="180"></label></div>
<label class="flex items-start gap-3 text-sm"><input type="checkbox" class="mt-1" formControlName="identityConfirmed">Comprobé la identidad de esta persona por un canal independiente y autorizo su acceso a toda la plataforma.</label>
<div class="grid gap-5 sm:grid-cols-2"><label class="org-label">Tu contraseña actual<input class="org-input" type="password" formControlName="password" autocomplete="current-password" maxlength="128"></label><label class="org-label">Código nuevo de tu autenticador<input class="org-input" formControlName="code" inputmode="numeric" autocomplete="one-time-code" maxlength="6"></label></div>
<p class="text-sm text-slate-600">Espera un nuevo código si acabas de iniciar sesión o confirmar otra operación. Los códigos de respaldo no se aceptan aquí.</p><button class="org-primary" [disabled]="busy()||invitation.invalid">Crear invitación privada</button></form>
}}
@if(ticket();as issued){<section class="org-card mt-6 border border-blue-200" aria-live="polite"><h2 class="text-xl font-bold">Invitación creada para {{issued.email}}</h2><p class="mt-3 text-slate-600">Comparte el código por un canal privado con esa persona. Solo se muestra ahora y vence el {{issued.expiresAt|date:'dd/MM/yyyy HH:mm'}}.</p><label class="org-label mt-5">Código privado de activación<input class="org-input font-mono" readonly [value]="issued.id+'.'+issued.activationToken" autocomplete="off"></label><p class="mt-4 text-sm">La persona debe abrir <a class="org-link" routerLink="/superadmin/activate">Activar cuenta</a> y pegar el código. La dirección de esa página no contiene secretos.</p><button class="org-secondary mt-5" (click)="ticket.set(null)">Ya compartí el código; ocultar</button></section>}
</section>`})
export class PlatformAdministratorsPage implements OnInit,OnDestroy {
  private readonly api=inject(PlatformAdministratorsApi);private readonly fb=inject(FormBuilder);private readonly destroyRef=inject(DestroyRef);
  readonly directory=signal<AdministratorDirectory|null>(null);readonly busy=signal(false);readonly error=signal('');readonly ticket=signal<AdministratorInvitation|null>(null);
  readonly selected=signal<{person:PlatformAdministrator;action:'revoke'|'status'}|null>(null);
  readonly invitationLabels:Record<string,string>={PENDING:'Invitación pendiente',EXPIRED:'Invitación vencida',REVOKED:'Invitación revocada',ACCEPTED:'Activado'};
  readonly invitation=this.fb.nonNullable.group({name:['',[Validators.required,Validators.minLength(3),Validators.maxLength(180)]],email:['',[Validators.required,Validators.email,Validators.maxLength(180)]],identityConfirmed:[false,Validators.requiredTrue],password:['',[Validators.required,Validators.maxLength(128)]],code:['',[Validators.required,Validators.pattern(/^[0-9]{6}$/)]]});
  readonly authorization=this.fb.nonNullable.group({password:['',[Validators.required,Validators.maxLength(128)]],code:['',[Validators.required,Validators.pattern(/^[0-9]{6}$/)]]});
  ngOnInit(){this.load();}
  load(page=0){this.run(this.api.list(page),value=>this.directory.set(value));}
  select(person:PlatformAdministrator,action:'revoke'|'status'){if(!this.directory()?.canManage||person.current)return;this.authorization.reset();this.selected.set({person,action});}
  cancel(){this.authorization.reset();this.selected.set(null);}
  invite(){if(this.invitation.invalid||!this.directory()?.canManage||this.busy())return;this.ticket.set(null);this.run(this.api.invite(this.invitation.getRawValue()),value=>{this.invitation.reset();this.ticket.set(value);this.reload();});}
  apply(){const selected=this.selected();if(!selected||this.authorization.invalid||!this.directory()?.canManage||this.busy())return;const proof=this.authorization.getRawValue();this.run(selected.action==='revoke'?this.api.revoke(selected.person.invitationId!,proof):this.api.status(selected.person.id,!selected.person.active,proof),()=>{this.cancel();this.reload();});}
  private reload(){this.api.list(this.directory()?.number??0).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({next:value=>this.directory.set(value),error:e=>this.error.set(requestError(e))});}
  private run<T>(request:Observable<T>,done:(value:T)=>void){if(this.busy())return;this.busy.set(true);this.error.set('');request.pipe(takeUntilDestroyed(this.destroyRef),finalize(()=>this.busy.set(false))).subscribe({next:done,error:e=>{this.invitation.patchValue({password:'',code:''});this.authorization.reset();this.error.set(e.status===401?'Revisa tu contraseña y utiliza un código nuevo del autenticador.':requestError(e));}});}
  ngOnDestroy(){this.invitation.reset();this.authorization.reset();this.ticket.set(null);this.selected.set(null);}
}
