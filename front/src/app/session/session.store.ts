import { HttpClient } from '@angular/common/http';
import { inject } from '@angular/core';
import { patchState, signalStore, withMethods, withState } from '@ngrx/signals';
import { catchError, map, Observable, of, switchMap, tap } from 'rxjs';
import { CsrfApi } from './csrf.api';

export interface LoginCredentials {
  identifier: string;
  password: string;
}

type SessionStatus = 'unknown' | 'authenticated' | 'anonymous';

export const SessionStore = signalStore(
  { providedIn: 'root' },
  withState({ status: 'unknown' as SessionStatus }),
  withMethods((store, http = inject(HttpClient), csrfApi = inject(CsrfApi)) => {
    let currentHeaders: Record<string, string> | undefined;
    const csrf = () => csrfApi.headers().pipe(
      tap(headers => { currentHeaders = headers; }),
    );
    function setStatus(status: SessionStatus): void {
      if (status === 'anonymous') currentHeaders = undefined;
      patchState(store, { status });
    }

    function sessionChanged(status: SessionStatus): Observable<void> {
      currentHeaders = undefined;
      setStatus(status);
      // Login and logout invalidate the previous token. If this read fails,
      // the next write still obtains a fresh token from the server.
      return csrf().pipe(map(() => undefined), catchError(() => of(undefined)));
    }

    return {
      setStatus,
      login(credentials: LoginCredentials): Observable<void> {
        return csrf().pipe(
          switchMap(headers => http.post<void>('/api/session', credentials, { headers })),
          switchMap(() => sessionChanged('authenticated')),
        );
      },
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
