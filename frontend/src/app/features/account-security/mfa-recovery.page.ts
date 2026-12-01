import { Component, OnDestroy, OnInit, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { Observable, finalize } from 'rxjs';
import QRCode from 'qrcode';
import { AuthService } from '../../core/auth.service';
import { MfaSetup } from '../../core/account-security.api';
import { MfaRecoveryApi, RecoveryEnabled, RecoveryProgress, RecoveryTicket, parseRecoveryCode, recoveryLabels } from '../../core/mfa-recovery.api';
import { OrganizationApi, requestError } from '../organization/organization.api';

@Component({imports:[ReactiveFormsModule,RouterLink,DatePipe],template:`
<section class="org-page max-w-3xl"><p class="org-eyebrow">Recuperación de acceso</p><h1 class="org-title">Recupera tu autenticador</h1>
<p class="org-description">Dos superadministradores deben comprobar tu identidad por un canal independiente. Después podrás vincular un nuevo autenticador con tu contraseña.</p>
@if(error()){<p class="org-error mt-6" role="alert">{{error()}}</p>}
@if(!ticket()){
<form class="org-card mt-7 space-y-5" [formGroup]="resumeForm" (ngSubmit)="resume()"><h2 class="text-xl font-bold">Continuar una solicitud</h2>
<label class="org-label">Código privado de recuperación<input class="org-input font-mono" type="password" formControlName="privateCode" autocomplete="off" maxlength="80"></label>
<p class="text-sm text-slate-600">Si todavía no tienes un código, inicia sesión con tu contraseña y elige «Perdí mi autenticador y mis códigos».</p>
<button class="org-primary" [disabled]="busy()||resumeForm.invalid">Consultar solicitud</button></form>
} @else if(result();as done){
<section class="org-card mt-7"><h2 class="text-xl font-bold">Autenticador recuperado</h2><p class="mt-3 text-slate-600">Las sesiones y los respaldos anteriores quedaron invalidados. Guarda estos diez códigos en un lugar privado: se muestran una sola vez.</p>
<ul class="mt-5 grid gap-2 font-mono sm:grid-cols-2">@for(code of done.recoveryCodes;track code){<li class="break-all rounded-lg bg-slate-50 p-3">{{code}}</li>}</ul>
<button class="org-primary mt-6" [disabled]="busy()" (click)="enter()">Ya guardé los códigos; ingresar</button></section>
} @else {
<section class="org-card mt-7"><h2 class="text-xl font-bold">Tu solicitud</h2><p class="mt-3 text-sm text-slate-600">Conserva este código privado. No lo compartas con revisores ni lo envíes por correo. Para localizar el caso, comparte únicamente el número de solicitud.</p>
<p class="mt-4 text-sm">Solicitud: <span class="break-all font-mono">{{ticket()?.id}}</span></p>
<details class="mt-4"><summary class="org-link cursor-pointer">Mostrar mi código privado</summary><input aria-label="Código privado para guardar" class="org-input mt-3 font-mono" readonly [value]="privateCode()" autocomplete="off"></details>
@if(progress();as state){<div class="org-info mt-5" role="status"><p class="font-semibold">{{labels[state.status]}} · {{state.approvals}} de 2 aprobaciones válidas</p><p class="mt-2 text-sm">Vence el {{state.expiresAt|date:'dd/MM/yyyy HH:mm'}}.</p></div>}
<div class="mt-5 flex flex-wrap gap-4"><button class="org-secondary" [disabled]="busy()" (click)="refresh()">Actualizar estado</button><button class="org-link" [disabled]="busy()" (click)="forget()">Usar otro código</button></div>
</section>
@if(progress()?.status==='APPROVED'&&progress()?.approvals===2){
<section class="org-card mt-6"><h2 class="text-xl font-bold">{{setup()?'Confirma el nuevo autenticador':'Prepara tu nuevo autenticador'}}</h2>
@if(setup();as prepared){<p class="mt-3 text-sm text-slate-600">Escanea el QR o introduce la clave. El autenticador anterior sigue activo hasta confirmar. Esta preparación vence el {{prepared.expiresAt|date:'HH:mm'}}.</p>
@if(qr()){<img [src]="qr()" alt="QR privado para tu nuevo autenticador" class="mt-4 size-56 max-w-full rounded-xl border border-slate-200">}
<code class="mt-4 block break-all rounded-lg bg-slate-50 p-3">{{prepared.secret}}</code>}
<form class="mt-5 space-y-5" [formGroup]="ownerForm" (ngSubmit)="setup()?confirm():prepare()">
<label class="org-label">Contraseña actual<input class="org-input" type="password" formControlName="password" autocomplete="current-password" maxlength="128"></label>
@if(setup()){<label class="org-label">Código del nuevo autenticador<input class="org-input" formControlName="code" inputmode="numeric" autocomplete="one-time-code" maxlength="6"></label>}
<button class="org-primary" [disabled]="busy()||ownerForm.controls.password.invalid||(setup()&&ownerForm.controls.code.invalid)">{{setup()?'Confirmar y recuperar acceso':'Preparar autenticador'}}</button>
</form></section>
}
@if(progress()?.status==='PENDING_REVIEW'||progress()?.status==='APPROVED'){
<details class="org-card mt-6"><summary class="cursor-pointer font-semibold">Cancelar esta recuperación</summary><form class="mt-5 space-y-4" [formGroup]="cancelForm" (ngSubmit)="cancel()"><p class="text-sm text-slate-600">Tu autenticador actual seguirá activo.</p><label class="org-label">Contraseña actual<input class="org-input" type="password" formControlName="password" autocomplete="current-password" maxlength="128"></label><button class="org-secondary" [disabled]="busy()||cancelForm.invalid">Confirmar cancelación</button></form></details>
}
}
<a class="org-link mt-7 inline-block" routerLink="/login">Volver al acceso institucional</a><a class="org-link ml-5 mt-7 inline-block" routerLink="/superadmin/login">Acceso de superadministración</a>
</section>`})
export class MfaRecoveryPage implements OnInit,OnDestroy {
  private readonly api=inject(MfaRecoveryApi);private readonly fb=inject(FormBuilder);
  private readonly auth=inject(AuthService);private readonly access=inject(OrganizationApi);private readonly router=inject(Router);
  readonly labels=recoveryLabels;readonly ticket=signal<RecoveryTicket|null>(null);readonly progress=signal<RecoveryProgress|null>(null);
  readonly setup=signal<MfaSetup|null>(null);readonly qr=signal('');readonly result=signal<RecoveryEnabled|null>(null);
  readonly error=signal('');readonly busy=signal(false);
  readonly resumeForm=this.fb.nonNullable.group({privateCode:['',[Validators.required,Validators.maxLength(80)]]});
  readonly ownerForm=this.fb.nonNullable.group({password:['',[Validators.required,Validators.maxLength(128)]],code:['',[Validators.required,Validators.pattern(/^[0-9]{6}$/)]]});
  readonly cancelForm=this.fb.nonNullable.group({password:['',[Validators.required,Validators.maxLength(128)]]});
  ngOnInit(){const ticket=this.api.stored();if(ticket){this.ticket.set(ticket);this.refresh();}}
  privateCode(){const value=this.ticket();return value?value.id+'.'+value.recoveryToken:'';}
  resume(){if(this.busy())return;const ticket=parseRecoveryCode(this.resumeForm.controls.privateCode.value);if(!ticket){this.error.set('Revisa el formato del código privado.');return;}this.ticket.set(ticket);this.api.save(ticket);this.resumeForm.reset();this.refresh();}
  refresh(){const ticket=this.ticket();if(!ticket)return;this.run(this.api.status(ticket),state=>{this.progress.set(state);if(state.status!=='APPROVED'||state.approvals!==2)this.clearSetup();});}
  prepare(){const ticket=this.ticket();if(!ticket||this.ownerForm.controls.password.invalid)return;this.run(this.api.setup(ticket,this.ownerForm.controls.password.value),prepared=>{this.ownerForm.reset();this.setup.set(prepared);this.qr.set('');void QRCode.toDataURL(prepared.otpauthUri,{width:240}).then(qr=>{if(this.setup()===prepared)this.qr.set(qr);}).catch(()=>this.error.set('Puedes configurar la clave manual si no aparece el QR.'));});}
  confirm(){const ticket=this.ticket();if(!ticket||!this.setup()||this.ownerForm.invalid)return;this.run(this.api.confirm(ticket,this.ownerForm.controls.password.value,this.ownerForm.controls.code.value),done=>{this.ownerForm.reset();this.clearSetup();this.api.clear();this.result.set(done);});}
  cancel(){const ticket=this.ticket();if(!ticket||this.cancelForm.invalid)return;this.run(this.api.cancel(ticket,this.cancelForm.controls.password.value),()=>{this.cancelForm.reset();this.clearSetup();this.api.clear();this.progress.update(p=>p?{...p,status:'CANCELLED'}:p);});}
  enter(){const done=this.result();if(!done||this.busy())return;this.auth.save(done.session);this.run(this.access.me(),p=>{this.result.set(null);this.forget();void this.router.navigate([p.role==='SUPER_ADMIN'?'/superadmin/organizations':p.onboarding?'/organization':'/dashboard']);});}
  forget(){this.api.clear();this.ticket.set(null);this.progress.set(null);this.result.set(null);this.clearSetup();this.resumeForm.reset();this.ownerForm.reset();this.cancelForm.reset();this.error.set('');}
  private clearSetup(){this.setup.set(null);this.qr.set('');this.ownerForm.reset();}
  private run<T>(request:Observable<T>,done:(value:T)=>void){if(this.busy())return;this.busy.set(true);this.error.set('');request.pipe(finalize(()=>this.busy.set(false))).subscribe({next:done,error:e=>{this.ownerForm.reset();this.cancelForm.reset();this.error.set(e.status===401?'No se pudo validar la recuperación. Comprueba el código privado, tu contraseña y las dos aprobaciones.':requestError(e));}});}
  ngOnDestroy(){this.clearSetup();this.cancelForm.reset();this.result.set(null);}
}
