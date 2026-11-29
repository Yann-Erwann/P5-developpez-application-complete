import { HttpErrorResponse } from '@angular/common/http';
import { Component, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { catchError, combineLatest, map, of, startWith, Subject, switchMap } from 'rxjs';
import { PrivateNavigationComponent } from '../../navigation/private-navigation.component';
import { SessionNavigation } from '../../session/session-navigation';
import { SessionStore } from '../../session/session.store';
import { ArticleCommentsComponent } from './article-comments.component';
import { ArticlesApi } from './articles.api';

@Component({
  standalone: true,
  imports: [PrivateNavigationComponent, RouterLink, ArticleCommentsComponent],
  templateUrl: './article-detail.component.html',
  styleUrl: './articles.component.scss',
})
export class ArticleDetailComponent {
  private readonly articles = inject(ArticlesApi);
  private readonly session = inject(SessionStore);
  private readonly sessionNavigation = inject(SessionNavigation);
  private readonly reload = new Subject<void>();
  private readonly dates = new Intl.DateTimeFormat('fr-FR', { dateStyle: 'long' });
  readonly state = toSignal(combineLatest([
    inject(ActivatedRoute).paramMap, this.reload.pipe(startWith(undefined)),
  ]).pipe(switchMap(([params]) => this.load(params.get('id')!))), { requireSync: true });

  private load(id: string) {
    return this.articles.detail(id).pipe(
      map(article => {
        this.session.setStatus('authenticated');
        return { status: 'ready' as const, article };
      }),
      catchError((error: HttpErrorResponse) => {
        if (error.status === 401) this.showLogin();
        return of({ status: error.status === 404 || error.status === 400 ? 'missing' as const : 'error' as const });
      }),
      startWith({ status: 'loading' as const }),
    );
  }

  retry(): void { this.reload.next(); }

  displayDate(value: string): string { return this.dates.format(new Date(value)); }

  showLogin(): void {
    this.sessionNavigation.redirectToLogin();
  }
}
