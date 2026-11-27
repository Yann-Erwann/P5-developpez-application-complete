import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';

export interface AccountProfile {
  id: number;
  email: string;
  username: string;
}

@Injectable({ providedIn: 'root' })
export class ProfileApi {
  private readonly http = inject(HttpClient);

  current() {
    return this.http.get<AccountProfile>('/api/me');
  }
}
