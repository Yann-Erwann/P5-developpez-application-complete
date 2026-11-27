import { HttpErrorResponse } from '@angular/common/http';
import { inject } from '@angular/core';
import { Router, UrlTree } from '@angular/router';
import { catchError, map, Observable, of } from 'rxjs';
import { ProfileApi } from '../pages/profile/profile.api';
import { SessionStore } from './session.store';

export function returningSessionGuard(): boolean | UrlTree | Observable<boolean | UrlTree> {
  const session = inject(SessionStore);
  const feedUrl = inject(Router).parseUrl('/feed');
  if (session.status() === 'anonymous') return true;
  if (session.status() === 'authenticated') return feedUrl;

  // On a fresh page load only the server can confirm the HttpOnly cookie.
  return inject(ProfileApi).current().pipe(
    map(() => {
      session.setStatus('authenticated');
      return feedUrl;
    }),
    catchError((error: HttpErrorResponse) => {
      if (error.status === 401) session.setStatus('anonymous');
      return of(true);
    }),
  );
}
