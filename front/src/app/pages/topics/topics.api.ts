import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';

export interface Topic {
  id: number;
  name: string;
  description: string;
  subscribed: boolean;
}

@Injectable({ providedIn: 'root' })
export class TopicsApi {
  private readonly http = inject(HttpClient);

  list(): Observable<Topic[]> {
    return this.http.get<Topic[]>('/api/topics');
  }

  followed(): Observable<Topic[]> {
    return this.http.get<Topic[]>('/api/topics', { params: { subscribed: true } });
  }
}
