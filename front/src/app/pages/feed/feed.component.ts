import { HttpErrorResponse } from '@angular/common/http';
import { Component, DestroyRef, inject, OnInit, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { PrivateNavigationComponent } from '../../navigation/private-navigation.component';
import { SessionNavigation } from '../../session/session-navigation';
import { SessionStore } from '../../session/session.store';
import { FeedApi, FeedOrder, FeedPage } from './feed.api';

@Component({
  selector: 'app-feed',
  standalone: true,
  imports: [PrivateNavigationComponent, RouterLink],
  templateUrl: './feed.component.html',
  styleUrl: './feed.component.scss',
})
export class FeedComponent implements OnInit {
  private readonly api = inject(FeedApi);
  private readonly session = inject(SessionStore);
  private readonly sessionNavigation = inject(SessionNavigation);
  private readonly destroyRef = inject(DestroyRef);
  private readonly dates = new Intl.DateTimeFormat('fr-FR', { dateStyle: 'medium' });

  readonly order = signal<FeedOrder>('desc');
  readonly result = signal<FeedPage | null>(null);
  readonly state = signal<'loading' | 'ready' | 'error'>('loading');
  private requestedPage = 0;

  ngOnInit(): void {
    this.load(0);
  }

  toggleOrder(): void {
    this.order.update(order => order === 'desc' ? 'asc' : 'desc');
    this.load(0);
  }

  load(page = this.requestedPage): void {
    this.requestedPage = page;
    this.state.set('loading');
    this.result.set(null);
    this.api.list(this.order(), page).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: result => {
        this.session.setStatus('authenticated');
        this.result.set(result);
        this.state.set('ready');
      },
      error: (error: HttpErrorResponse) => {
        if (error.status === 401) this.showLogin();
        else this.state.set('error');
      },
    });
  }

  displayDate(isoDate: string): string {
    return this.dates.format(new Date(isoDate));
  }

  showLogin(): void {
    this.result.set(null);
    this.sessionNavigation.redirectToLogin();
  }
}
