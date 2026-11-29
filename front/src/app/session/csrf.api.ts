import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { map, Observable } from 'rxjs';

/** Accès au jeton CSRF que le serveur associe à la session du navigateur. */
@Injectable({ providedIn: 'root' })
export class CsrfApi {
  private readonly http = inject(HttpClient);

  /** Lit le jeton courant et construit l'en-tête à joindre à une requête d'écriture. */
  headers(): Observable<Record<string, string>> {
    return this.http.get<{ token: string }>('/api/csrf').pipe(
      map(({ token }) => ({ 'X-CSRF-TOKEN': token })),
    );
  }
}
