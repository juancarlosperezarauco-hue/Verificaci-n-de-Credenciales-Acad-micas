import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { AuthResponse } from './models';
import { MfaSetup } from './account-security.api';

export interface PlatformAdministrator {
  id:string;name:string|null;email:string;active:boolean;mfaEnabled:boolean;current:boolean;
  invitationStatus:'PENDING'|'ACCEPTED'|'REVOKED'|'EXPIRED'|null;invitationId:string|null;invitationExpiresAt:string|null;
}
export interface AdministratorDirectory {
  content:PlatformAdministrator[];number:number;size:number;totalElements:number;totalPages:number;
  eligibleReviewers:number;recoveryReady:boolean;canManage:boolean;
}
export interface ActivationProof {id:string;activationToken:string;}
export interface AdministratorInvitation extends ActivationProof {email:string;expiresAt:string;}
export interface InvitationInspection {name:string;email:string;status:string;expiresAt:string;}
export interface AdministratorActivation {session:AuthResponse;recoveryCodes:string[];}
export interface AdministratorAuthorization {password:string;code:string;}

export function parseActivationCode(value:string):ActivationProof|null {
  const match=/^([a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12})\.([A-Za-z0-9_-]{43})$/i.exec(value.trim());
  return match?{id:match[1],activationToken:match[2]}:null;
}

@Injectable({providedIn:'root'})
export class PlatformAdministratorsApi {
  private readonly http=inject(HttpClient);
  private readonly base='/api/platform/security/administrators';
  list(page=0){return this.http.get<AdministratorDirectory>(this.base,{params:{page,size:10}});}
  invite(body:AdministratorAuthorization&{name:string;email:string;identityConfirmed:boolean}){return this.http.post<AdministratorInvitation>(this.base+'/invitations',body);}
  revoke(id:string,authorization:AdministratorAuthorization){return this.http.post<void>(this.base+'/invitations/'+id+'/revoke',authorization);}
  status(id:string,active:boolean,authorization:AdministratorAuthorization){return this.http.post<void>(this.base+'/'+id+'/status',{active,...authorization});}
  inspect(proof:ActivationProof){return this.http.post<InvitationInspection>('/api/auth/platform-invitations/inspect',proof);}
  setup(proof:ActivationProof,password:string){return this.http.post<MfaSetup>('/api/auth/platform-invitations/setup',{...proof,password});}
  confirm(proof:ActivationProof,password:string,code:string){return this.http.post<AdministratorActivation>('/api/auth/platform-invitations/confirm',{...proof,password,code});}
}
