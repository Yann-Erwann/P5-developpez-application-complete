import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';

import { switchMap } from 'rxjs';
import { CsrfApi } from '../../session/csrf.api';

export interface ProfileUpdate {
  username?: string;
  email?: string;
  currentPassword?: string;
  newPassword?: string;
}

export interface AccountProfile {
  id: number;
  email: string;
  username: string;
}

@Injectable({ providedIn: 'root' })
export class ProfileApi {
  private readonly http = inject(HttpClient);

  private readonly csrf = inject(CsrfApi);

  update(changes: ProfileUpdate) {
    return this.csrf.headers().pipe(
      switchMap(headers => this.http.patch<AccountProfile>('/api/me', changes, { headers })),
    );
  }

  current() {
    return this.http.get<AccountProfile>('/api/me');
  }
}
