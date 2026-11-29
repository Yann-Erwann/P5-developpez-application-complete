import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, switchMap } from 'rxjs';
import { CsrfApi } from '../../session/csrf.api';
import { FeedArticle } from '../feed/feed.api';

/** Données de publication saisies par le membre. L'API déduit l'auteur de la session. */
export interface ArticleDraft {
  topicId: number;
  title: string;
  body: string;
}

/** Commentaire publié avec l'identité publique de son auteur et l'horodatage serveur. */
export interface ArticleComment {
  id: number;
  body: string;
  author: FeedArticle['author'];
  createdAt: string;
}

/** Article intégral accompagné d'une page de commentaires, du plus ancien au plus récent. */
export interface ArticleDetail extends Omit<FeedArticle, 'excerpt'> {
  body: string;
  comments: ArticleComment[];
  /** Identifiant à transmettre pour lire la suite, ou `null` en fin de discussion. */
  nextCommentCursor: number | null;
}

/** Accès HTTP aux articles et à leurs discussions pour le membre connecté. */
@Injectable({ providedIn: 'root' })
export class ArticlesApi {
  private readonly http = inject(HttpClient);
  private readonly csrf = inject(CsrfApi);

  /** Publie le brouillon et émet l'identifiant de l'article créé. */
  publish(draft: ArticleDraft): Observable<{ id: number }> {
    return this.csrf.headers().pipe(switchMap(headers => this.http.post<{ id: number }>('/api/articles', draft, { headers })));
  }

  /** Ajoute un commentaire à la discussion et émet la version enregistrée par le serveur. */
  comment(articleId: number, body: string): Observable<ArticleComment> {
    return this.csrf.headers().pipe(switchMap(headers =>
      this.http.post<ArticleComment>(`/api/articles/${articleId}/comments`, { body }, { headers })));
  }

  /**
   * Lit l'article et une page de sa discussion.
   * @param id - Identifiant de l'article issu de la route.
   * @param afterComment - Curseur de la page précédente, ou `null` pour commencer la lecture.
   */
  detail(id: string, afterComment: number | null = null): Observable<ArticleDetail> {
    const params = afterComment === null ? undefined : { afterComment };
    return this.http.get<ArticleDetail>('/api/articles/' + encodeURIComponent(id), { params });
  }
}
