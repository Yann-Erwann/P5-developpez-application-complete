import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable, switchMap } from 'rxjs';
import { CsrfApi } from '../../session/csrf.api';

export interface Registration {
  username: string;
  email: string;
  password: string;
}

@Injectable({ providedIn: 'root' })
export class RegistrationApi {
  private readonly csrf = inject(CsrfApi);
  private readonly http = inject(HttpClient);

  create(account: Registration): Observable<{ id: number; username: string }> {
    return this.csrf.headers().pipe(
      switchMap(headers => this.http.post<{ id: number; username: string }>('/api/users', account, { headers })),
    );
  }
}
