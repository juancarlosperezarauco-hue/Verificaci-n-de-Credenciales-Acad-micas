import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { AuthService } from './auth.service';
import { OrganizationApi } from '../features/organization/organization.api';
import { catchError, map, of } from 'rxjs';
import { HttpErrorResponse } from '@angular/common/http';

export const authGuard: CanActivateFn = () => {
  const auth = inject(AuthService);
  const router=inject(Router);
  if(!auth.isAuthenticated()) return router.createUrlTree(['/login']);
  if(auth.current()?.role === 'SUPER_ADMIN') return router.createUrlTree(['/superadmin/organizations']);
  return auth.current()?.role !== 'STUDENT' || router.createUrlTree(['/student/account']);
};

export const permissionGuard: CanActivateFn = (route,state) => {
  const auth=inject(AuthService);const api=inject(OrganizationApi);const router=inject(Router);
  const login=route.data['roles']?.includes('SUPER_ADMIN')?'/superadmin/login':'/login';
  if(!auth.isAuthenticated())return router.createUrlTree([login]);
  const token=auth.current()?.token??null;
  return api.me().pipe(map(p=>{
    if(p.onboarding && !route.data['allowOnboarding'])return router.createUrlTree(['/organization']);
    const permission=route.data['permission'] as string | undefined;
    const anyPermissions=route.data['anyPermissions'] as string[] | undefined;
    const roles=route.data['roles'] as string[] | undefined;
    return (!permission||p.permissions.includes(permission))&&(!anyPermissions||anyPermissions.some(value=>p.permissions.includes(value)))&&(!roles||roles.includes(p.role))
      ? true : router.createUrlTree(['/access-denied']);
  }),catchError((error:unknown)=>{
    if((auth.current()?.token??null)!==token)return of(false);
    if(error instanceof HttpErrorResponse && error.status===401 && error.error?.code==='AUTHENTICATION_REQUIRED') {
      auth.logout();api.access.set(null);
      return of(router.createUrlTree([login],{queryParams:{reason:'expired'}}));
    }
    if(error instanceof HttpErrorResponse && error.status===403)
      return of(router.createUrlTree(['/access-denied']));
    return of(router.createUrlTree(['/connection-error'],{queryParams:{returnTo:state.url}}));
  }));
};

export const studentGuard: CanActivateFn = () => {
  const auth=inject(AuthService); const router=inject(Router);
  if(!auth.isAuthenticated())return router.createUrlTree(['/student/login']);
  return auth.current()?.role === 'STUDENT' || router.createUrlTree(['/dashboard']);
};
