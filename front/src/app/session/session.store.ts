import { HttpClient } from '@angular/common/http';
import { inject } from '@angular/core';
import { patchState, signalStore, withMethods, withState } from '@ngrx/signals';
import { catchError, map, Observable, of, switchMap, tap } from 'rxjs';

export interface LoginCredentials {
  identifier: string;
  password: string;
}

type SessionStatus = 'unknown' | 'authenticated' | 'anonymous';

export const SessionStore = signalStore(
  { providedIn: 'root' },
  withState({ status: 'unknown' as SessionStatus }),
  withMethods((store, http = inject(HttpClient)) => {
    let currentToken: string | undefined;
    const csrf = () => http.get<{ token: string }>('/api/csrf').pipe(
      map(response => response.token),
      tap(token => { currentToken = token; }),
    );
    function setStatus(status: SessionStatus): void {
      if (status === 'anonymous') currentToken = undefined;
      patchState(store, { status });
    }

    function sessionChanged(status: SessionStatus): Observable<void> {
      currentToken = undefined;
      setStatus(status);
      // Login and logout invalidate the previous token. If this read fails,
      // the next write still obtains a fresh token from the server.
      return csrf().pipe(map(() => undefined), catchError(() => of(undefined)));
    }

    return {
      setStatus,
      login(credentials: LoginCredentials): Observable<void> {
        return csrf().pipe(
          switchMap(token => http.post<void>('/api/session', credentials, {
            headers: { 'X-CSRF-TOKEN': token },
          })),
          switchMap(() => sessionChanged('authenticated')),
        );
      },
      logout(): Observable<void> {
        const tokenForWrite = currentToken ? of(currentToken) : csrf();
        return tokenForWrite.pipe(
          switchMap(token => http.delete<void>('/api/session', {
            headers: { 'X-CSRF-TOKEN': token },
          })),
          tap({ error: () => { currentToken = undefined; } }),
          switchMap(() => sessionChanged('anonymous')),
        );
      },
    };
  }),
);
