import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';

import { Observable, switchMap } from 'rxjs';
import { CsrfApi } from '../../session/csrf.api';

/**
 * Champs modifiés du profil. Le changement du mot de passe exige le mot de passe actuel
 * et le nouveau dans la même requête.
 */
export interface ProfileUpdate {
  username?: string;
  email?: string;
  currentPassword?: string;
  newPassword?: string;
}

/** Identité privée du membre connecté telle que renvoyée par l'API. */
export interface AccountProfile {
  id: number;
  email: string;
  username: string;
}

/** Accès au profil que le serveur associe au cookie de session courant. */
@Injectable({ providedIn: 'root' })
export class ProfileApi {
  private readonly http = inject(HttpClient);

  private readonly csrf = inject(CsrfApi);

  /** Émet le profil sauvegardé. Si le mot de passe change, le serveur révoque les sessions du compte. */
  update(changes: ProfileUpdate): Observable<AccountProfile> {
    return this.csrf.headers().pipe(
      switchMap(headers => this.http.patch<AccountProfile>('/api/me', changes, { headers })),
    );
  }

  /** Lit l'identité du membre, y compris son adresse électronique. */
  current(): Observable<AccountProfile> {
    return this.http.get<AccountProfile>('/api/me');
  }
}
