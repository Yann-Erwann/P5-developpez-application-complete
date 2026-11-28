import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, switchMap } from 'rxjs';
import { CsrfApi } from '../../session/csrf.api';
import { FeedArticle } from '../feed/feed.api';

export interface ArticleDraft {
  topicId: number;
  title: string;
  body: string;
}

export interface ArticleComment {
  id: number;
  body: string;
  author: FeedArticle['author'];
  createdAt: string;
}

export interface ArticleDetail extends Omit<FeedArticle, 'excerpt'> {
  body: string;
  comments: ArticleComment[];
  nextCommentCursor: number | null;
}

@Injectable({ providedIn: 'root' })
export class ArticlesApi {
  private readonly http = inject(HttpClient);
  private readonly csrf = inject(CsrfApi);

  publish(draft: ArticleDraft): Observable<{ id: number }> {
    return this.csrf.headers().pipe(switchMap(headers => this.http.post<{ id: number }>('/api/articles', draft, { headers })));
  }

  comment(articleId: number, body: string): Observable<ArticleComment> {
    return this.csrf.headers().pipe(switchMap(headers =>
      this.http.post<ArticleComment>(`/api/articles/${articleId}/comments`, { body }, { headers })));
  }

  detail(id: string, afterComment: number | null = null): Observable<ArticleDetail> {
    const params = afterComment === null ? undefined : { afterComment };
    return this.http.get<ArticleDetail>('/api/articles/' + encodeURIComponent(id), { params });
  }
}
