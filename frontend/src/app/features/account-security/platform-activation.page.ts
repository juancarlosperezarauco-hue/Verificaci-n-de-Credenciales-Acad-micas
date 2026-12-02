import { Component, DestroyRef, OnDestroy, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { DatePipe } from '@angular/common';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { Observable, finalize } from 'rxjs';
import QRCode from 'qrcode';
import { AuthService } from '../../core/auth.service';
import { MfaSetup } from '../../core/account-security.api';
import { ActivationProof, AdministratorActivation, InvitationInspection, PlatformAdministratorsApi, parseActivationCode } from '../../core/platform-administrators.api';
import { requestError } from '../organization/organization.api';

@Component({imports:[ReactiveFormsModule,RouterLink,DatePipe],template:`
<section class="org-page max-w-3xl"><p class="org-eyebrow">Invitación privada</p><h1 class="org-title">Activa tu cuenta de superadministración</h1><p class="org-description">Elige una contraseña y vincula tu autenticador para supervisar la plataforma.</p>
@if(error()){<p class="org-error mt-6" role="alert">{{error()}}</p>}
@if(result();as done){<section class="org-card mt-7"><h2 class="text-xl font-bold">Cuenta activada</h2><p class="mt-3 text-slate-600">Guarda estos diez códigos de recuperación fuera de este dispositivo. Solo se muestran ahora y cada uno puede usarse una vez.</p><ul class="mt-5 grid gap-2 font-mono sm:grid-cols-2">@for(code of done.recoveryCodes;track code){<li class="break-all rounded-lg bg-slate-50 p-3">{{code}}</li>}</ul><button class="org-primary mt-6" (click)="enter()">Ya guardé los códigos; ingresar</button></section>}
@else if(!inspection()){
<form class="org-card mt-7 space-y-5" [formGroup]="ticketForm" (ngSubmit)="inspect()"><h2 class="text-xl font-bold">Comprueba tu invitación</h2><label class="org-label">Código privado de activación<input class="org-input font-mono" type="password" formControlName="privateCode" autocomplete="off" maxlength="80"></label><p class="text-sm text-slate-600">Solicita el código a la persona que te invitó. No lo publiques ni lo incluyas en enlaces.</p><button class="org-primary" [disabled]="busy()||ticketForm.invalid">Consultar invitación</button></form>
}@else if(inspection();as state){
<section class="org-card mt-7"><h2 class="text-xl font-bold">{{state.name}}</h2><p class="mt-2 text-slate-600">{{state.email}}</p><p class="mt-2 text-sm text-slate-500">Vence {{state.expiresAt|date:'dd/MM/yyyy HH:mm'}}.</p>
@if(state.status!=='PENDING'){<p class="org-info mt-5" role="status">Esta invitación ya se utilizó, se revocó o venció. Solicita una nueva invitación si aún no activaste tu cuenta.</p>}
@else{
@if(setup();as prepared){<h3 class="mt-6 text-lg font-bold">Vincula tu autenticador</h3><p class="mt-3 text-sm text-slate-600">Escanea el QR con tu aplicación autenticadora o introduce la clave manual. Después confirma la contraseña que elegiste y un código del autenticador. Esta preparación vence a las {{prepared.expiresAt|date:'HH:mm'}}.</p>@if(qr()){<img [src]="qr()" alt="QR privado de tu autenticador" class="mt-5 size-56 max-w-full rounded-xl border border-slate-200">}<code class="mt-4 block break-all rounded-lg bg-slate-50 p-3">{{prepared.secret}}</code>}
<form class="mt-6 space-y-5" [formGroup]="ownerForm" (ngSubmit)="setup()?confirm():prepare()"><label class="org-label">{{setup()?'Confirma tu contraseña':'Elige tu contraseña'}}<input class="org-input" type="password" formControlName="password" autocomplete="new-password" maxlength="72"></label>
@if(!setup()){<label class="org-label">Repite la contraseña<input class="org-input" type="password" formControlName="repeat" autocomplete="new-password" maxlength="72"></label><p class="text-sm text-slate-600">Entre 10 y 72 caracteres.</p>}
@else{<label class="org-label">Código del autenticador<input class="org-input" formControlName="code" inputmode="numeric" autocomplete="one-time-code" maxlength="6"></label>}
<button class="org-primary" [disabled]="busy()||ownerForm.controls.password.invalid||(setup()&&ownerForm.controls.code.invalid)">{{setup()?'Confirmar y activar cuenta':'Preparar autenticador'}}</button></form>
}
<button class="org-link mt-6" [disabled]="busy()" (click)="reset()">Usar otro código</button></section>}
<a class="org-link mt-7 inline-block" routerLink="/superadmin/login">Volver al acceso de superadministración</a></section>`})
export class PlatformActivationPage implements OnDestroy {
  private readonly api=inject(PlatformAdministratorsApi);private readonly fb=inject(FormBuilder);private readonly auth=inject(AuthService);private readonly router=inject(Router);private readonly destroyRef=inject(DestroyRef);
  private proof:ActivationProof|null=null;
  readonly inspection=signal<InvitationInspection|null>(null);readonly setup=signal<MfaSetup|null>(null);readonly qr=signal('');readonly result=signal<AdministratorActivation|null>(null);readonly busy=signal(false);readonly error=signal('');
  readonly ticketForm=this.fb.nonNullable.group({privateCode:['',[Validators.required,Validators.maxLength(80)]]});
  readonly ownerForm=this.fb.nonNullable.group({password:['',[Validators.required,Validators.minLength(10),Validators.maxLength(72)]],repeat:[''],code:['',[Validators.required,Validators.pattern(/^[0-9]{6}$/)]]});
  inspect(){if(this.busy())return;const proof=parseActivationCode(this.ticketForm.controls.privateCode.value);if(!proof){this.error.set('Revisa el formato del código privado.');return;}this.run(this.api.inspect(proof),state=>{this.proof=proof;this.inspection.set(state);this.ticketForm.reset();});}
  prepare(){if(!this.proof||this.ownerForm.controls.password.invalid||this.busy())return;const value=this.ownerForm.getRawValue();if(value.password!==value.repeat){this.error.set('Las contraseñas deben coincidir.');return;}this.run(this.api.setup(this.proof,value.password),prepared=>{this.ownerForm.reset();this.setup.set(prepared);void QRCode.toDataURL(prepared.otpauthUri,{width:240}).then(qr=>{if(this.setup()===prepared)this.qr.set(qr);}).catch(()=>this.error.set('Puedes utilizar la clave manual si no aparece el QR.'));});}
  confirm(){if(!this.proof||!this.setup()||this.ownerForm.controls.password.invalid||this.ownerForm.controls.code.invalid||this.busy())return;const value=this.ownerForm.getRawValue();this.run(this.api.confirm(this.proof,value.password,value.code),done=>{this.proof=null;this.setup.set(null);this.qr.set('');this.ownerForm.reset();this.result.set(done);});}
  enter(){const done=this.result();if(!done)return;this.auth.save(done.session);this.result.set(null);void this.router.navigate(['/superadmin/organizations']);}
  reset(){this.proof=null;this.inspection.set(null);this.setup.set(null);this.qr.set('');this.result.set(null);this.ticketForm.reset();this.ownerForm.reset();this.error.set('');}
  private run<T>(request:Observable<T>,done:(value:T)=>void){if(this.busy())return;this.busy.set(true);this.error.set('');request.pipe(takeUntilDestroyed(this.destroyRef),finalize(()=>this.busy.set(false))).subscribe({next:done,error:e=>{this.ownerForm.reset();this.error.set(e.status===401?'No se pudo validar la invitación. Revisa su vigencia, la contraseña y el código del autenticador. Tras cinco intentos fallidos necesitarás una nueva invitación.':requestError(e));}});}
  ngOnDestroy(){this.reset();}
}
