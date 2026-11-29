import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';

/** Sens du tri par date de publication, puis par identifiant lorsque les dates coïncident. */
export type FeedOrder = 'asc' | 'desc';

/** Aperçu d'un article dans le fil, avec son thème et l'identité publique de son auteur. */
export interface FeedArticle {
  id: number;
  title: string;
  excerpt: string;
  createdAt: string;
  author: { id: number; username: string };
  topic: { id: number; name: string };
}

/** Page du fil. Le serveur signale une page suivante avec `hasNext`. */
export interface FeedPage {
  items: FeedArticle[];
  page: number;
  size: number;
  hasNext: boolean;
}

/** Lit le fil personnalisé à partir des abonnements du titulaire de la session. */
@Injectable({ providedIn: 'root' })
export class FeedApi {
  private readonly http = inject(HttpClient);

  /**
   * Charge une page avec la taille par défaut du serveur.
   * @param order - Sens du tri demandé.
   * @param page - Numéro de page, à partir de zéro.
   */
  list(order: FeedOrder, page: number): Observable<FeedPage> {
    return this.http.get<FeedPage>('/api/feed', { params: { order, page } });
  }
}
