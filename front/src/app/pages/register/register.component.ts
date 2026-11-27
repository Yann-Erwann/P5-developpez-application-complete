import { HttpErrorResponse } from '@angular/common/http';
import { Component, DestroyRef, ElementRef, inject, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { finalize } from 'rxjs';
import { passwordValidator, trimIdentifier, usernameValidator } from '../../session/identity.validators';
import { RegistrationApi } from './registration.api';

function retryMessage(retryAfter: string | null): string {
  const seconds = Number(retryAfter);
  if (!retryAfter || !/^\d+$/.test(retryAfter) || !Number.isSafeInteger(seconds) || seconds < 1) {
    return 'Trop de tentatives. Patientez un moment avant de réessayer.';
  }
  const wholeMinutes = seconds % 60 === 0;
  const duration = wholeMinutes ? seconds / 60 : seconds;
  const unit = wholeMinutes ? 'minute' : 'seconde';
  return 'Trop de tentatives. Réessayez dans ' + duration + ' ' + unit + (duration === 1 ? '.' : 's.');
}

@Component({
  selector: 'app-register',
  standalone: true,
  imports: [ReactiveFormsModule, RouterLink],
  templateUrl: './register.component.html',
  styleUrls: ['../auth-form.scss', './register.component.scss'],
})
export class RegisterComponent {
  private readonly fb = inject(NonNullableFormBuilder);
  private readonly api = inject(RegistrationApi);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);
  private readonly formElement = viewChild.required<ElementRef<HTMLFormElement>>('formElement');

  readonly form = this.fb.group({
    username: ['', [Validators.required, usernameValidator]],
    email: ['', [Validators.required, Validators.email, Validators.maxLength(254)]],
    password: ['', [Validators.required, passwordValidator]],
  });
  readonly busy = signal(false);
  readonly error = signal('');
  readonly passwordFocused = signal(false);

  normalizeEmail(): void {
    const field = this.form.controls.email;
    const email = trimIdentifier(field.value);
    if (email !== field.value) field.setValue(email);
  }

  submit(): void {
    if (this.busy()) return;
    this.error.set('');
    this.normalizeEmail();
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      this.formElement().nativeElement.querySelector<HTMLInputElement>('input.ng-invalid')?.focus();
      return;
    }

    const { username, email, password } = this.form.getRawValue();
    this.busy.set(true);
    this.api.create({ username: trimIdentifier(username), email, password }).pipe(
      takeUntilDestroyed(this.destroyRef),
      finalize(() => this.busy.set(false)),
    ).subscribe({
      next: () => {
        this.form.controls.password.reset();
        void this.router.navigateByUrl('/login', { replaceUrl: true, info: 'account-created' });
      },
      error: (error: HttpErrorResponse) => {
        if (error.status === 409) {
          this.error.set('Ce nom d’utilisateur ou cette adresse e-mail est déjà utilisé.');
        } else if (error.status === 400) {
          this.error.set('Vérifiez les informations saisies avant de réessayer.');
        } else if (error.status === 429) {
          this.error.set(retryMessage(error.headers.get('Retry-After')));
        } else {
          this.error.set('Inscription impossible. Veuillez réessayer.');
        }
      },
    });
  }
}
