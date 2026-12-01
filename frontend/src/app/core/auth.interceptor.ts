import { HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { DOCUMENT } from '@angular/common';
import { AuthService } from './auth.service';

export const authInterceptor: HttpInterceptorFn = (request, next) => {
  const token = inject(AuthService).token();
  const origin = inject(DOCUMENT).location.origin;
  const target = new URL(request.url, origin);
  if (target.origin !== origin || !target.pathname.startsWith('/api/')) return next(request);
  if (target.pathname.startsWith('/api/public/') || target.pathname.startsWith('/api/auth/')) {
    return next(request.clone({ headers: request.headers.delete('Authorization') }));
  }
  return next(token && !request.headers.has('Authorization')
    ? request.clone({ setHeaders: { Authorization: `Bearer ${token}` } }) : request);
};
