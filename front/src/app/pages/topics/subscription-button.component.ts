import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, DestroyRef, inject, input, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { finalize } from 'rxjs';
import { Topic, TopicsApi } from './topics.api';

@Component({
  selector: 'app-subscription-button',
  standalone: true,
  template: `
    <button type="button" [class.remove]="action() === 'unsubscribe'" [class.following]="alreadyFollowing()"
      [disabled]="alreadyFollowing()" [attr.aria-disabled]="busy() || alreadyFollowing()"
      [attr.aria-describedby]="'topic-' + topic().id" [attr.aria-busy]="busy()" (click)="submit()">
      {{ label() }}
    </button>
    @if (error()) { <p role="alert">{{ error() }}</p> }
  `,
  styleUrl: './subscription-button.component.scss',
})
export class SubscriptionButtonComponent {
  private readonly api = inject(TopicsApi);
  private readonly destroyRef = inject(DestroyRef);
  readonly topic = input.required<Topic>();
  readonly action = input.required<'subscribe' | 'unsubscribe'>();
  readonly changed = output<void>();
  readonly sessionExpired = output<void>();
  readonly busy = signal(false);
  readonly error = signal('');
  readonly alreadyFollowing = computed(() => this.action() === 'subscribe' && this.topic().subscribed);
  readonly label = computed(() => {
    if (this.alreadyFollowing()) return 'Déjà abonné';
    if (this.busy()) return this.action() === 'subscribe' ? 'Abonnement…' : 'Désabonnement…';
    return this.action() === 'subscribe' ? 'S’abonner' : 'Se désabonner';
  });

  submit(): void {
    if (this.busy() || this.alreadyFollowing()) return;
    this.error.set('');
    this.busy.set(true);
    this.api.setSubscription(this.topic().id, this.action() === 'subscribe').pipe(
      takeUntilDestroyed(this.destroyRef),
      finalize(() => this.busy.set(false)),
    ).subscribe({
      next: () => this.changed.emit(),
      error: (error: HttpErrorResponse) => {
        if (error.status === 401) this.sessionExpired.emit();
        else if (error.status === 404) this.error.set('Ce thème n’est plus disponible. Rechargez la page.');
        else this.error.set('Impossible de modifier l’abonnement. Veuillez réessayer.');
      },
    });
  }
}
