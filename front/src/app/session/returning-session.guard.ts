import { HttpErrorResponse } from '@angular/common/http';
import { inject } from '@angular/core';
import { Router, UrlTree } from '@angular/router';
import { catchError, map, Observable, of } from 'rxjs';
import { TopicsApi } from '../pages/topics/topics.api';
import { SessionStore } from './session.store';

export function returningSessionGuard(): boolean | UrlTree | Observable<boolean | UrlTree> {
  const session = inject(SessionStore);
  const catalogUrl = inject(Router).parseUrl('/topics');
  if (session.status() === 'anonymous') return true;
  if (session.status() === 'authenticated') return catalogUrl;

  // On a fresh page load only the server can confirm the HttpOnly cookie.
  return inject(TopicsApi).list().pipe(
    map(() => {
      session.setStatus('authenticated');
      return catalogUrl;
    }),
    catchError((error: HttpErrorResponse) => {
      if (error.status === 401) session.setStatus('anonymous');
      return of(true);
    }),
  );
}
