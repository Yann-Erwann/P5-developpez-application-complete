import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable, switchMap } from 'rxjs';
import { CsrfApi } from '../../session/csrf.api';

/** Données d'inscription. Le pseudo et l'adresse électronique servent ensuite d'identifiants de connexion. */
export interface Registration {
  username: string;
  email: string;
  password: string;
}

/** Inscription depuis l'espace public avec le jeton CSRF de la session anonyme. */
@Injectable({ providedIn: 'root' })
export class RegistrationApi {
  private readonly csrf = inject(CsrfApi);
  private readonly http = inject(HttpClient);

  /** Crée le compte et émet son identité publique. Une connexion explicite ouvre ensuite la session membre. */
  create(account: Registration): Observable<{ id: number; username: string }> {
    return this.csrf.headers().pipe(
      switchMap(headers => this.http.post<{ id: number; username: string }>('/api/users', account, { headers })),
    );
  }
}
