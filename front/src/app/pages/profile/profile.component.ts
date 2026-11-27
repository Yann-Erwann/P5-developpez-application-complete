import { HttpErrorResponse } from '@angular/common/http';
import { Component, DestroyRef, inject, OnInit, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Router } from '@angular/router';
import { forkJoin } from 'rxjs';
import { PrivateNavigationComponent } from '../../navigation/private-navigation.component';
import { SessionStore } from '../../session/session.store';
import { Topic, TopicsApi } from '../topics/topics.api';
import { AccountProfile, ProfileApi } from './profile.api';

type ProfileState =
  | { status: 'loading' | 'error' }
  | { status: 'loaded'; account: AccountProfile; subscriptions: Topic[] };

@Component({
  selector: 'app-profile',
  standalone: true,
  imports: [PrivateNavigationComponent],
  templateUrl: './profile.component.html',
  styleUrl: './profile.component.scss',
})
export class ProfileComponent implements OnInit {
  private readonly api = inject(ProfileApi);
  private readonly topics = inject(TopicsApi);
  private readonly session = inject(SessionStore);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);
  readonly state = signal<ProfileState>({ status: 'loading' });

  ngOnInit(): void {
    this.load();
  }

  load(): void {
    this.state.set({ status: 'loading' });
    forkJoin({ account: this.api.current(), subscriptions: this.topics.followed() })
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: ({ account, subscriptions }) => {
          this.session.setStatus('authenticated');
          this.state.set({ status: 'loaded', account, subscriptions });
        },
        error: (error: HttpErrorResponse) => {
          if (error.status === 401) this.showLogin();
          else this.state.set({ status: 'error' });
        },
      });
  }

  showLogin(): void {
    this.state.set({ status: 'loading' });
    this.session.setStatus('anonymous');
    void this.router.navigateByUrl('/login', { replaceUrl: true });
  }
}
