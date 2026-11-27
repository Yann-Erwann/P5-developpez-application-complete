import { HttpErrorResponse } from '@angular/common/http';
import { Component, DestroyRef, ElementRef, inject, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { AbstractControl, NonNullableFormBuilder, ReactiveFormsModule, ValidationErrors, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { finalize } from 'rxjs';
import { RegistrationApi } from './registration.api';

// Registration strips Unicode whitespace and the four extra Java whitespace controls.
function trimIdentifier(value: string): string {
  return value.replace(/^[\s\u001c-\u001f]+|[\s\u001c-\u001f]+$/gu, '');
}

function usernameValidator(control: AbstractControl<string>): ValidationErrors | null {
  const username = trimIdentifier(control.value);
  return username && [...username].length <= 64 && !/[\p{Cc}\p{Cs}]/u.test(username)
    ? null : { username: true };
}

function passwordValidator({ value }: AbstractControl<string>): ValidationErrors | null {
  return [...value].length >= 8 && value.length <= 1024 && !/\p{Cs}/u.test(value)
    && /\p{Lu}/u.test(value) && /\p{Ll}/u.test(value) && /\p{Nd}/u.test(value)
    && /[\p{P}\p{S}]/u.test(value) ? null : { password: true };
}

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
