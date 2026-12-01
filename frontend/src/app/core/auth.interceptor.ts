import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { DOCUMENT } from '@angular/common';
import { Router } from '@angular/router';
import { catchError, throwError } from 'rxjs';
import { AuthService } from './auth.service';

export const authInterceptor: HttpInterceptorFn = (request, next) => {
  const auth = inject(AuthService);
  const router = inject(Router);
  const token = auth.token();
  const role = auth.current()?.role;
  const origin = inject(DOCUMENT).location.origin;
  const target = new URL(request.url, origin);
  if (target.origin !== origin || !target.pathname.startsWith('/api/')) return next(request);
  if (target.pathname.startsWith('/api/public/') || target.pathname.startsWith('/api/auth/')) {
    return next(request.clone({ headers: request.headers.delete('Authorization') }));
  }
  const authorized = token && !request.headers.has('Authorization')
    ? request.clone({ setHeaders: { Authorization: `Bearer ${token}` } }) : request;
  return next(authorized).pipe(catchError((error: unknown) => {
    if (error instanceof HttpErrorResponse && error.status === 401
        && error.error?.code === 'AUTHENTICATION_REQUIRED' && token
        && authorized.headers.get('Authorization') === `Bearer ${token}`
        && auth.token() === token) {
      auth.logout();
      const login = role === 'STUDENT' ? '/student/login'
        : role === 'SUPER_ADMIN' ? '/superadmin/login' : '/login';
      void router.navigate([login], { queryParams: { reason: 'expired' }, replaceUrl: true });
    }
    return throwError(() => error);
  }));
};
