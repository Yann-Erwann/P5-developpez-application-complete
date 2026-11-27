import { HttpErrorResponse } from '@angular/common/http';
import { Component, DestroyRef, inject, OnInit, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Router } from '@angular/router';
import { PrivateNavigationComponent } from '../../navigation/private-navigation.component';
import { SessionStore } from '../../session/session.store';
import { Topic, TopicsApi } from './topics.api';

@Component({
  selector: 'app-topics',
  standalone: true,
  imports: [PrivateNavigationComponent],
  templateUrl: './topics.component.html',
  styleUrls: ['./topics.component.scss'],
})
export class TopicsComponent implements OnInit {
  private readonly api = inject(TopicsApi);
  private readonly router = inject(Router);
  private readonly session = inject(SessionStore);
  private readonly destroyRef = inject(DestroyRef);

  readonly state = signal<'loading' | 'loaded' | 'error'>('loading');
  readonly topics = signal<Topic[]>([]);

  ngOnInit(): void {
    this.load();
  }

  load(): void {
    this.state.set('loading');
    this.topics.set([]);
    this.api.list().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: topics => {
        this.session.setStatus('authenticated');
        this.topics.set(topics);
        this.state.set('loaded');
      },
      error: (error: HttpErrorResponse) => {
        if (error.status === 401) this.showLogin();
        else this.state.set('error');
      },
    });
  }

  showLogin(): void {
    this.session.setStatus('anonymous');
    this.topics.set([]);
    void this.router.navigateByUrl('/login', { replaceUrl: true });
  }
}
