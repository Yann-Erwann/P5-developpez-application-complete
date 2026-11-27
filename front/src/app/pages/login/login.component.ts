import { HttpErrorResponse } from '@angular/common/http';
import { Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { finalize } from 'rxjs';
import { SessionStore } from '../../session/session.store';

@Component({
  selector: 'app-login',
  standalone: true,
  imports: [ReactiveFormsModule, RouterLink],
  templateUrl: './login.component.html',
  styleUrls: ['../auth-form.scss', './login.component.scss'],
})
export class LoginComponent {
  private readonly session = inject(SessionStore);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);
  private readonly fb = inject(NonNullableFormBuilder);

  readonly passwordChanged = this.router.getCurrentNavigation()?.extras.info === 'password-changed';
  readonly accountCreated = this.router.getCurrentNavigation()?.extras.info === 'account-created';
  readonly form = this.fb.group({
    identifier: ['', [Validators.required, Validators.pattern(/\S/)]],
    password: ['', Validators.required],
  });
  readonly busy = signal(false);
  readonly error = signal('');

  submit(): void {
    if (this.busy()) return;
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }

    this.busy.set(true);
    this.error.set('');
    const { identifier, password } = this.form.getRawValue();
    this.session.login({ identifier: identifier.trim(), password }).pipe(
      takeUntilDestroyed(this.destroyRef),
      finalize(() => this.busy.set(false)),
    ).subscribe({
      next: () => { void this.router.navigateByUrl('/topics', { replaceUrl: true }); },
      error: (error: HttpErrorResponse) => {
        this.error.set(error.status === 401
          ? 'L’identifiant ou le mot de passe est incorrect.'
          : 'Connexion impossible. Veuillez réessayer.');
      },
    });
  }
}
