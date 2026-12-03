import { Component, DestroyRef, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { finalize } from 'rxjs';
import QRCode from 'qrcode';
import { cycleError, Page } from '../academic/academic.api';
import { CredentialSelection, IssuedShare, ShareCandidate, ShareDetail, ShareFilters, ShareSummary, SharingApi, shareUrl } from './sharing.api';

@Component({imports:[FormsModule,DatePipe,RouterLink],templateUrl:'./student-sharing.page.html'})
export class StudentSharingPage {
  private readonly api=inject(SharingApi);private readonly destroy=inject(DestroyRef);
  readonly filters=signal<ShareFilters>({institutions:[],years:[],types:[]});
  readonly documents=signal<Page<ShareCandidate>>({items:[],total:0,page:0,size:10});
  readonly shares=signal<Page<ShareSummary>>({items:[],total:0,page:0,size:10});
  readonly selected=signal<ShareCandidate[]>([]);private readonly selection=new CredentialSelection();
  readonly busy=signal(false);readonly loading=signal(false);readonly historyLoading=signal(false);readonly error=signal('');readonly message=signal('');
  readonly reviewing=signal(false);readonly detail=signal<ShareDetail|null>(null);
  readonly generated=signal<{id:string;url:string;qr:string;expiresAt:string|null;count:number}|null>(null);
  readonly confirmation=signal<{action:'rotate'|'revoke';item:ShareSummary}|null>(null);
  institution='';year='';type='';label='';expiry='none';
  constructor(){this.api.filters().pipe(takeUntilDestroyed()).subscribe({next:r=>this.filters.set(r),error:e=>this.error.set(cycleError(e))});this.load();this.loadShares();}
  filter(){return {institutionId:this.institution||undefined,year:this.year?Number(this.year):undefined,type:this.type||undefined};}
  load(page=0){if(this.loading())return;this.loading.set(true);this.api.candidates(this.filter(),page).pipe(takeUntilDestroyed(this.destroy),finalize(()=>this.loading.set(false))).subscribe({next:r=>this.documents.set(r),error:e=>this.error.set(cycleError(e))});}
  loadShares(page=0){this.historyLoading.set(true);this.api.list(page).pipe(takeUntilDestroyed(this.destroy),finalize(()=>this.historyLoading.set(false))).subscribe({next:r=>this.shares.set(r),error:e=>this.error.set(cycleError(e))});}
  has(id:string){return this.selection.has(id);}
  toggle(item:ShareCandidate){if(this.has(item.credentialId))this.selection.remove(item.credentialId);else try{this.selection.add([item]);}catch(e){this.error.set((e as Error).message);}this.selected.set(this.selection.items);}
  remove(id:string){this.selection.remove(id);this.selected.set(this.selection.items);}
  clear(){this.selection.clear();this.selected.set([]);this.reviewing.set(false);}
  selectAll(){if(this.busy())return;this.busy.set(true);this.error.set('');this.api.selectAll(this.filter()).pipe(takeUntilDestroyed(this.destroy),finalize(()=>this.busy.set(false))).subscribe({next:r=>{try{this.selection.add(r);this.selected.set(this.selection.items);}catch(e){this.error.set((e as Error).message);}},error:e=>this.error.set(cycleError(e))});}
  create(){
    if(this.busy()||!this.reviewing()||!this.selected().length||this.label.length>140)return;
    this.busy.set(true);this.error.set('');this.generated.set(null);
    this.api.create({label:this.label,credentialIds:this.selected().map(c=>c.credentialId),expiresInDays:this.expiry==='none'?null:Number(this.expiry)}).pipe(takeUntilDestroyed(this.destroy),finalize(()=>this.busy.set(false))).subscribe({next:r=>{void this.showQr(r);this.clear();this.loadShares();},error:e=>this.error.set(cycleError(e))});
  }
  async showQr(result:IssuedShare){
    const url=shareUrl(result.token);this.generated.set({id:result.id,url,qr:'',expiresAt:result.expiresAt,count:result.count});
    try{const qr=await QRCode.toDataURL(url,{width:400,margin:4,errorCorrectionLevel:'M'});if(this.generated()?.url===url)this.generated.update(current=>current?{...current,qr}:null);}catch{this.message.set('El enlace se creó. Puedes copiarlo; no se pudo dibujar el QR.');}
    this.message.set('Guarda este QR o copia el enlace antes de salir. Para obtener otro después deberás renovar el QR, lo que desactiva el anterior.');
  }
  async copy(){try{const url=this.generated()?.url;if(url)await navigator.clipboard.writeText(url);this.message.set('Enlace copiado. Puedes compartirlo con la persona que verificará tus documentos.');}catch{this.message.set('Selecciona y copia el enlace que aparece debajo del QR.');}}
  inspect(item:ShareSummary){if(this.busy())return;this.busy.set(true);this.api.detail(item.id).pipe(takeUntilDestroyed(this.destroy),finalize(()=>this.busy.set(false))).subscribe({next:r=>this.detail.set(r),error:e=>this.error.set(cycleError(e))});}
  confirm(){
    const request=this.confirmation();if(!request||this.busy())return;this.busy.set(true);this.error.set('');
    if(this.generated()?.id===request.item.id)this.generated.set(null);
    const done=()=>{this.confirmation.set(null);this.detail.set(null);this.loadShares(this.shares().page);};
    if(request.action==='rotate')this.api.rotate(request.item.id).pipe(takeUntilDestroyed(this.destroy),finalize(()=>this.busy.set(false))).subscribe({next:r=>{void this.showQr(r);done();},error:e=>this.error.set(cycleError(e))});
    else this.api.revoke(request.item.id).pipe(takeUntilDestroyed(this.destroy),finalize(()=>this.busy.set(false))).subscribe({next:()=>{this.message.set('Dejaste de compartir esta selección. Su enlace y QR ya no permiten consultar ni descargar los documentos.');done();},error:e=>this.error.set(cycleError(e))});
  }
  status(value:string){return ({ACTIVE:'Activo',REVOKED:'Desactivado',EXPIRED:'Vencido'} as Record<string,string>)[value]??value;}
}
