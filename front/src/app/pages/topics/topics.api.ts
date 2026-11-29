import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable, switchMap } from 'rxjs';
import { CsrfApi } from '../../session/csrf.api';

/** Thème du catalogue avec l'état d'abonnement du membre connecté. */
export interface Topic {
  id: number;
  name: string;
  description: string;
  subscribed: boolean;
}

/** Adaptateur HTTP du catalogue et des abonnements du membre. */
@Injectable({ providedIn: 'root' })
export class TopicsApi {
  private readonly http = inject(HttpClient);

  private readonly csrf = inject(CsrfApi);

  /**
   * Applique l'état d'abonnement souhaité pour un thème.
   * @param topicId - Identifiant du thème dans le catalogue.
   * @param subscribed - `true` pour suivre le thème, `false` pour se désabonner.
   */
  setSubscription(topicId: number, subscribed: boolean): Observable<void> {
    const url = `/api/me/subscriptions/${topicId}`;
    return this.csrf.headers().pipe(switchMap(headers => subscribed
      ? this.http.put<void>(url, null, { headers })
      : this.http.delete<void>(url, { headers })));
  }

  /** Lit tout le catalogue, y compris les thèmes auxquels le membre est déjà abonné. */
  list(): Observable<Topic[]> {
    return this.http.get<Topic[]>('/api/topics');
  }

  /** Lit uniquement les thèmes auxquels le membre est abonné. */
  followed(): Observable<Topic[]> {
    return this.http.get<Topic[]>('/api/topics', { params: { subscribed: true } });
  }
}
