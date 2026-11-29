import { HttpClient } from '@angular/common/http';
import { inject } from '@angular/core';
import { patchState, signalStore, withMethods, withState } from '@ngrx/signals';
import { catchError, map, Observable, of, switchMap, tap } from 'rxjs';
import { CsrfApi } from './csrf.api';

/** Couple présenté à la connexion. L'identifiant peut être le pseudo ou l'adresse électronique. */
export interface LoginCredentials {
  identifier: string;
  password: string;
}

/** L'état initial reste inconnu tant que le serveur n'a pas confirmé ou refusé la session. */
type SessionStatus = 'unknown' | 'authenticated' | 'anonymous';

/** Suit l'état de la session côté client et conserve en mémoire l'en-tête CSRF de la prochaine déconnexion. */
export const SessionStore = signalStore(
  { providedIn: 'root' },
  withState({ status: 'unknown' as SessionStatus }),
  withMethods((store, http = inject(HttpClient), csrfApi = inject(CsrfApi)) => {
    let currentHeaders: Record<string, string> | undefined;
    const csrf = () => csrfApi.headers().pipe(
      tap(headers => { currentHeaders = headers; }),
    );
    /** Enregistre l'état observé et oublie le jeton conservé lorsque le membre redevient anonyme. */
    function setStatus(status: SessionStatus): void {
      if (status === 'anonymous') currentHeaders = undefined;
      patchState(store, { status });
    }

    function sessionChanged(status: SessionStatus): Observable<void> {
      currentHeaders = undefined;
      setStatus(status);
      // Le prochain appel pourra redemander un jeton si son renouvellement échoue.
      return csrf().pipe(map(() => undefined), catchError(() => of(undefined)));
    }

    return {
      setStatus,
      /** Authentifie le membre puis renouvelle l'en-tête CSRF après la rotation de la session. */
      login(credentials: LoginCredentials): Observable<void> {
        return csrf().pipe(
          switchMap(headers => http.post<void>('/api/session', credentials, { headers })),
          switchMap(() => sessionChanged('authenticated')),
        );
      },
      /** Révoque la session côté serveur, puis passe à l'état anonyme en cas de succès. */
      logout(): Observable<void> {
        const headersForWrite = currentHeaders ? of(currentHeaders) : csrf();
        return headersForWrite.pipe(
          switchMap(headers => http.delete<void>('/api/session', { headers })),
          tap({ error: () => { currentHeaders = undefined; } }),
          switchMap(() => sessionChanged('anonymous')),
        );
      },
    };
  }),
);
