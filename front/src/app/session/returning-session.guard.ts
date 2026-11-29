import { HttpErrorResponse } from '@angular/common/http';
import { inject } from '@angular/core';
import { Router, UrlTree } from '@angular/router';
import { catchError, map, Observable, of } from 'rxjs';
import { ProfileApi } from '../pages/profile/profile.api';
import { SessionStore } from './session.store';

/**
 * Oriente un membre connecté vers le fil lorsqu'il ouvre une page publique.
 * Si l'état est inconnu, consulte le profil. Une erreur de lecture laisse la page publique accessible.
 */
export function returningSessionGuard(): boolean | UrlTree | Observable<boolean | UrlTree> {
  const session = inject(SessionStore);
  const feedUrl = inject(Router).parseUrl('/feed');
  if (session.status() === 'anonymous') return true;
  if (session.status() === 'authenticated') return feedUrl;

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
