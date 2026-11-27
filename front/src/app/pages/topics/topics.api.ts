import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable, switchMap } from 'rxjs';
import { CsrfApi } from '../../session/csrf.api';

export interface Topic {
  id: number;
  name: string;
  description: string;
  subscribed: boolean;
}

@Injectable({ providedIn: 'root' })
export class TopicsApi {
  private readonly http = inject(HttpClient);

  private readonly csrf = inject(CsrfApi);

  setSubscription(topicId: number, subscribed: boolean): Observable<void> {
    const url = `/api/me/subscriptions/${topicId}`;
    return this.csrf.headers().pipe(switchMap(headers => subscribed
      ? this.http.put<void>(url, null, { headers })
      : this.http.delete<void>(url, { headers })));
  }

  list(): Observable<Topic[]> {
    return this.http.get<Topic[]>('/api/topics');
  }

  followed(): Observable<Topic[]> {
    return this.http.get<Topic[]>('/api/topics', { params: { subscribed: true } });
  }
}
