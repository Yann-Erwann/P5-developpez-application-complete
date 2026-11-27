import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { map, Observable } from 'rxjs';

@Injectable({ providedIn: 'root' })
export class CsrfApi {
  private readonly http = inject(HttpClient);

  headers(): Observable<Record<string, string>> {
    return this.http.get<{ token: string }>('/api/csrf').pipe(
      map(({ token }) => ({ 'X-CSRF-TOKEN': token })),
    );
  }
}
