import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { AuthResponse } from './models';
import { MfaSetup } from './account-security.api';

export interface RecoveryTicket {id:string;recoveryToken:string;expiresAt?:string;}
export type RecoveryState='PENDING_REVIEW'|'APPROVED'|'REJECTED'|'COMPLETED'|'CANCELLED'|'EXPIRED';
export interface RecoveryProgress {id:string;status:RecoveryState;approvals:number;expiresAt:string;}
export interface RecoveryCase extends RecoveryProgress {
  userId:string;name:string|null;email:string;organization:string|null;role:string;
  reason:string;myDecision:'APPROVE'|'REJECT'|null;canReview:boolean;createdAt:string;
}
export interface RecoveryCases {content:RecoveryCase[];number:number;size:number;totalElements:number;totalPages:number;}
export interface RecoveryEnabled {session:AuthResponse;recoveryCodes:string[];}
const STORAGE='credential_mfa_recovery';
const BASE='/api/auth/mfa/account-recovery';
export const recoveryLabels:Record<RecoveryState,string>={PENDING_REVIEW:'En revisión',APPROVED:'Aprobada',REJECTED:'Rechazada',COMPLETED:'Completada',CANCELLED:'Cancelada',EXPIRED:'Vencida'};
export function parseRecoveryCode(value:string):RecoveryTicket|null {
  const match=/^([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12})\.([A-Za-z0-9_-]{43})$/i.exec(value.trim());
  return match?{id:match[1],recoveryToken:match[2]}:null;
}
@Injectable({providedIn:'root'})
export class MfaRecoveryApi {
  private readonly http=inject(HttpClient);
  private currentTicket:RecoveryTicket|null=null;
  request(challengeToken:string,reason:string){return this.http.post<RecoveryTicket>(BASE+'/request',{challengeToken,reason});}
  status(ticket:RecoveryTicket){return this.http.post<RecoveryProgress>(BASE+'/status',this.proof(ticket));}
  setup(ticket:RecoveryTicket,password:string){return this.http.post<MfaSetup>(BASE+'/setup',{...this.proof(ticket),password});}
  confirm(ticket:RecoveryTicket,password:string,code:string){return this.http.post<RecoveryEnabled>(BASE+'/confirm',{...this.proof(ticket),password,code});}
  cancel(ticket:RecoveryTicket,password:string){return this.http.post<void>(BASE+'/cancel',{...this.proof(ticket),password});}
  cases(page=0){return this.http.get<RecoveryCases>('/api/platform/security/mfa-account-recovery',{params:{page,size:10}});}
  review(id:string,decision:'APPROVE'|'REJECT',method:string,identityConfirmed:boolean,password:string){
    return this.http.post<RecoveryProgress>('/api/platform/security/mfa-account-recovery/'+encodeURIComponent(id)+'/reviews',{decision,method:method||null,identityConfirmed,password});
  }
  save(ticket:RecoveryTicket){this.currentTicket=ticket;try{sessionStorage.setItem(STORAGE,ticket.id+'.'+ticket.recoveryToken);}catch{/* Retain it in memory so the owner can copy it. */}}
  stored(){if(this.currentTicket)return {id:this.currentTicket.id,recoveryToken:this.currentTicket.recoveryToken};try{return parseRecoveryCode(sessionStorage.getItem(STORAGE)??'');}catch{return null;}}
  clear(){this.currentTicket=null;try{sessionStorage.removeItem(STORAGE);}catch{/* Storage may be disabled. */}}
  private proof(ticket:RecoveryTicket){return {id:ticket.id,recoveryToken:ticket.recoveryToken};}
}
