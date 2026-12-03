import { Component, DestroyRef, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { Meta } from '@angular/platform-browser';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { finalize, Subscription } from 'rxjs';
import { cycleError, downloadBlob } from '../academic/academic.api';
import { DocumentCheck } from '../../core/api.service';
import { SharedCredential, SharedView, SharingApi, shareToken } from './sharing.api';

@Component({imports:[DatePipe,FormsModule,RouterLink],templateUrl:'./public-sharing.page.html'})
export class PublicSharingPage {
  private readonly api=inject(SharingApi);private readonly route=inject(ActivatedRoute);private readonly meta=inject(Meta);private readonly destroy=inject(DestroyRef);
  private token='';private lookup?:Subscription;private revision=0;
  readonly result=signal<SharedView|null>(null);readonly loading=signal(false);readonly error=signal('');readonly working=signal('');
  readonly checks=signal<Record<string,DocumentCheck>>({});readonly operationError=signal('');input='';
  constructor(){
    const previous=this.meta.getTag('name="robots"')?.content;
    this.meta.updateTag({name:'robots',content:'noindex,nofollow,noarchive'});
    this.route.fragment.pipe(takeUntilDestroyed()).subscribe(fragment=>{const token=new URLSearchParams(fragment??'').get('token');if(token){this.input='';this.open(token);}});
    this.destroy.onDestroy(()=>{this.lookup?.unsubscribe();this.token='';if(previous)this.meta.updateTag({name:'robots',content:previous});else this.meta.removeTag('name="robots"');});
  }
  open(raw=this.input){
    this.lookup?.unsubscribe();this.revision++;this.result.set(null);this.checks.set({});this.error.set('');this.operationError.set('');this.token='';
    const token=shareToken(raw);if(!token){this.error.set('Pega un enlace de credenciales compartidas válido.');return;}
    this.token=token;this.loading.set(true);
    this.lookup=this.api.view(token).pipe(takeUntilDestroyed(this.destroy),finalize(()=>this.loading.set(false))).subscribe({next:r=>this.result.set(r),error:e=>this.error.set(e.status===404?'Esta selección no está disponible: el enlace puede haber vencido o dejado de compartirse.':cycleError(e))});
  }
  download(c:SharedCredential){
    if(this.working()||!this.token)return;const revision=this.revision;this.working.set(c.credentialId);this.operationError.set('');
    this.api.document(this.token,c.credentialId).pipe(takeUntilDestroyed(this.destroy),finalize(()=>this.working.set(''))).subscribe({next:blob=>{if(revision===this.revision)downloadBlob(blob,c.documentName??'credencial.pdf');},error:e=>this.operationError.set(e.status===404?'El documento dejó de estar compartido. Actualiza la consulta.':cycleError(e))});
  }
  compare(event:Event,c:SharedCredential){
    const input=event.target as HTMLInputElement,file=input.files?.[0];input.value='';if(!file||this.working()||!this.token)return;
    this.operationError.set('');if(file.size>10*1024*1024){this.operationError.set('El PDF debe tener hasta 10 MiB.');return;}
    const revision=this.revision;this.working.set(c.credentialId);this.checks.update(all=>{const next={...all};delete next[c.credentialId];return next;});
    this.api.check(this.token,c.credentialId,file).pipe(takeUntilDestroyed(this.destroy),finalize(()=>this.working.set(''))).subscribe({next:r=>{if(revision===this.revision)this.checks.update(all=>({...all,[c.credentialId]:r}));},error:e=>this.operationError.set(e.status===404?'El documento dejó de estar compartido. Actualiza la consulta.':cycleError(e))});
  }
  refresh(){if(this.token)this.open(this.token);}
  issuer(status:string){return ({ACTIVE:'Activa',APPROVED:'Aprobada',SUSPENDED:'Suspendida',INACTIVE:'Inactiva',DEACTIVATED:'Desactivada',PENDING_REVIEW:'Pendiente de revisión',OBSERVED:'Observada'} as Record<string,string>)[status]??status;}
  signature(check:DocumentCheck){return !check.hashMatches?'El archivo no coincide con esta credencial':check.signature.status==='UNSIGNED'?'PDF sin firma criptográfica':check.signature.status==='VALID'?'Firma íntegra y firmante coincidente':'Firma inválida, incompleta o firmante diferente';}
}
