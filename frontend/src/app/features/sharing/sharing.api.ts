import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { map } from 'rxjs';
import { Page } from '../academic/academic.api';
import { PublicCredential } from '../../core/models';
import { DocumentCheck } from '../../core/api.service';

export interface ShareCandidate { credentialId:string; organization:string; holderName:string; credentialType:string; title:string; status:string; issuedAt?:string|null; documentName?:string|null; }
export interface SharedCredential extends ShareCandidate { institutionType:string; institutionLogoUrl?:string|null; issuerStatus:string; verificationCode:string; revokedAt?:string|null; signatureRecorded:boolean; testSignature:boolean; }
export interface ShareFilters { institutions:{id:string;name:string}[]; years:number[]; types:string[]; }
export interface SelectionFilter {institutionId?:string;year?:number;type?:string;}
export interface ShareSummary {id:string;label:string;status:'ACTIVE'|'REVOKED'|'EXPIRED';count:number;createdAt:string;expiresAt:string|null;}
export interface ShareDetail {share:ShareSummary;items:SharedCredential[];}
export interface IssuedShare {id:string;token:string;expiresAt:string|null;count:number;}
export interface SharedView {items:SharedCredential[];expiresAt:string|null;}

/** No URL is followed: proof is sent only to this application's configured API. */
export function shareToken(raw:string):string|null {
  let token=raw.trim();
  if(!/^[A-Za-z0-9_-]{43}$/.test(token)){
    try{const url=new URL(token);if(!['https:','http:'].includes(url.protocol)||url.pathname!=='/shared-credentials')return null;token=new URLSearchParams(url.hash.slice(1)).get('token')??'';}catch{return null;}
  }
  return /^[A-Za-z0-9_-]{43}$/.test(token)?token:null;
}
export function shareUrl(token:string,origin=window.location.origin):string {
  if(!/^[A-Za-z0-9_-]{43}$/.test(token))throw new Error('El enlace recibido no es válido.');
  return origin+'/shared-credentials#token='+token;
}
export class CredentialSelection {
  private entries=new Map<string,ShareCandidate>();
  get items(){return [...this.entries.values()];}
  has(id:string){return this.entries.has(id);}
  remove(id:string){this.entries.delete(id);}
  clear(){this.entries.clear();}
  add(items:ShareCandidate[]){
    const next=new Map(this.entries);for(const item of items)next.set(item.credentialId,item);
    if(next.size>200)throw new Error('Puedes compartir hasta 200 documentos por QR. Reduce la selección.');
    this.entries=next;
  }
}
@Injectable({providedIn:'root'})
export class SharingApi {
  private readonly http=inject(HttpClient);
  private readonly path='/api/me/credential-shares';
  filters(){return this.http.get<ShareFilters>('/api/me/credentials/filters');}
  candidates(filter:SelectionFilter,page=0){
    let params=new HttpParams().set('page',page).set('size',10);
    if(filter.institutionId)params=params.set('institutionId',filter.institutionId);
    if(filter.year)params=params.set('year',filter.year);
    if(filter.type)params=params.set('type',filter.type);
    return this.http.get<Page<PublicCredential>>('/api/me/credentials/page',{params}).pipe(map(result=>({...result,items:result.items.filter(c=>!!c.credentialId).map(c=>({credentialId:c.credentialId!,organization:c.organization,holderName:c.holderName,credentialType:c.credentialType,title:c.title,status:c.status,issuedAt:c.issuedAt,documentName:c.documentName}))})));
  }
  selectAll(filter:SelectionFilter){return this.http.post<ShareCandidate[]>(this.path+'/selection',filter);}
  list(page=0){return this.http.get<Page<ShareSummary>>(this.path,{params:{page,size:10}});}
  create(body:{label:string;credentialIds:string[];expiresInDays:number|null}){return this.http.post<IssuedShare>(this.path,body);}
  detail(id:string){return this.http.get<ShareDetail>(this.path+'/'+encodeURIComponent(id));}
  rotate(id:string){return this.http.post<IssuedShare>(this.path+'/'+encodeURIComponent(id)+'/rotate',{});}
  revoke(id:string){return this.http.delete<void>(this.path+'/'+encodeURIComponent(id));}
  view(token:string){return this.http.post<SharedView>('/api/public/credential-shares/view',{token});}
  document(token:string,id:string){return this.http.post('/api/public/credential-shares/documents/'+encodeURIComponent(id),{token},{responseType:'blob'});}
  check(token:string,id:string,file:File){const body=new FormData();body.append('token',token);body.append('file',file);return this.http.post<DocumentCheck>('/api/public/credential-shares/check-document/'+encodeURIComponent(id),body);}
}
