import { NgTemplateOutlet } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, DestroyRef, inject, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RouterLink, RouterLinkActive } from '@angular/router';
import { finalize } from 'rxjs';
import { SessionStore } from '../session/session.store';

@Component({
  selector: 'app-private-navigation',
  standalone: true,
  imports: [NgTemplateOutlet, RouterLink, RouterLinkActive],
  templateUrl: './private-navigation.component.html',
  styleUrl: './private-navigation.component.scss',
})
export class PrivateNavigationComponent {
  private readonly session = inject(SessionStore);
  private readonly destroyRef = inject(DestroyRef);
  readonly signedOut = output<void>();
  readonly loggingOut = signal(false);
  readonly error = signal('');

  logout(): void {
    if (this.loggingOut()) return;
    this.loggingOut.set(true);
    this.error.set('');
    this.session.logout().pipe(
      takeUntilDestroyed(this.destroyRef),
      finalize(() => this.loggingOut.set(false)),
    ).subscribe({
      next: () => this.signedOut.emit(),
      error: (error: HttpErrorResponse) => {
        if (error.status === 401) this.signedOut.emit();
        else this.error.set('Déconnexion impossible. Veuillez réessayer.');
      },
    });
  }
}
