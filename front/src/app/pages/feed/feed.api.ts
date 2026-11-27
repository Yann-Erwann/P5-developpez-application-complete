import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';

export type FeedOrder = 'asc' | 'desc';

export interface FeedArticle {
  id: number;
  title: string;
  excerpt: string;
  createdAt: string;
  author: { id: number; username: string };
  topic: { id: number; name: string };
}

export interface FeedPage {
  items: FeedArticle[];
  page: number;
  size: number;
  hasNext: boolean;
}

@Injectable({ providedIn: 'root' })
export class FeedApi {
  private readonly http = inject(HttpClient);

  list(order: FeedOrder, page: number): Observable<FeedPage> {
    return this.http.get<FeedPage>('/api/feed', { params: { order, page } });
  }
}
