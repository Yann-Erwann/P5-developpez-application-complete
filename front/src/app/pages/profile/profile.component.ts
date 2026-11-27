import { HttpErrorResponse } from '@angular/common/http';
import { Component, DestroyRef, inject, OnInit, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Router } from '@angular/router';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { passwordValidator, trimIdentifier, usernameValidator } from '../../session/identity.validators';
import { finalize, forkJoin } from 'rxjs';
import { PrivateNavigationComponent } from '../../navigation/private-navigation.component';
import { SessionStore } from '../../session/session.store';
import { SubscriptionButtonComponent } from '../topics/subscription-button.component';
import { Topic, TopicsApi } from '../topics/topics.api';
import { AccountProfile, ProfileApi, ProfileUpdate } from './profile.api';

type ProfileState =
  | { status: 'loading' | 'error' }
  | { status: 'loaded'; account: AccountProfile; subscriptions: Topic[] };

@Component({
  selector: 'app-profile',
  standalone: true,
  imports: [PrivateNavigationComponent, ReactiveFormsModule, SubscriptionButtonComponent],
  templateUrl: './profile.component.html',
  styleUrl: './profile.component.scss',
})
export class ProfileComponent implements OnInit {
  private readonly api = inject(ProfileApi);
  private readonly topics = inject(TopicsApi);
  private readonly session = inject(SessionStore);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);
  readonly form = inject(NonNullableFormBuilder).group({
    username: ['', usernameValidator],
    email: ['', [Validators.required, Validators.email, Validators.maxLength(254)]],
    newPassword: ['', passwordValidator],
    currentPassword: [''],
  });
  readonly saving = signal(false);
  readonly error = signal('');
  readonly feedback = signal('');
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
          this.form.reset({ username: account.username, email: account.email });
          this.session.setStatus('authenticated');
          this.state.set({ status: 'loaded', account, subscriptions });
        },
        error: (error: HttpErrorResponse) => {
          if (error.status === 401) this.showLogin();
          else this.state.set({ status: 'error' });
        },
      });
  }

  save(): void {
    const profile = this.state();
    if (profile.status !== 'loaded' || this.saving()) return;
    this.error.set('');
    this.feedback.set('');
    const { username, email, newPassword, currentPassword } = this.form.getRawValue();
    const normalizedEmail = trimIdentifier(email);
    this.form.controls.email.setValue(normalizedEmail);
    if (this.form.invalid || (newPassword && !currentPassword)) {
      this.form.markAllAsTouched();
      this.error.set('Vérifiez les champs du profil.');
      return;
    }
    const changes: ProfileUpdate = {};
    if (trimIdentifier(username) !== profile.account.username) changes.username = trimIdentifier(username);
    if (normalizedEmail !== profile.account.email) changes.email = normalizedEmail;
    if (newPassword) Object.assign(changes, { newPassword, currentPassword });
    if (!Object.keys(changes).length) {
      this.feedback.set('Votre profil est déjà à jour.');
      return;
    }
    this.saving.set(true);
    this.api.update(changes).pipe(
      takeUntilDestroyed(this.destroyRef),
      finalize(() => this.saving.set(false)),
    ).subscribe({
      next: account => {
        this.form.reset({ username: account.username, email: account.email });
        if (newPassword) {
          this.showLogin('password-changed');
        } else {
          this.state.update(current => current.status === 'loaded' ? { ...current, account } : current);
          this.feedback.set('Votre profil a été sauvegardé.');
        }
      },
      error: (error: HttpErrorResponse) => {
        if (error.status === 401) this.showLogin();
        else if (error.status === 409) this.error.set('Ce nom d’utilisateur ou cette adresse e-mail est déjà utilisé.');
        else if (error.status === 422) this.error.set('Votre mot de passe actuel est incorrect.');
        else this.error.set('La sauvegarde a échoué. Vérifiez les champs et réessayez.');
      },
    });
  }

  unsubscribed(topicId: number, card: HTMLElement, heading: HTMLElement): void {
    if (card.contains(card.ownerDocument.activeElement)) heading.focus();
    this.state.update(current => current.status === 'loaded'
      ? { ...current, subscriptions: current.subscriptions.filter(topic => topic.id !== topicId) }
      : current);
  }

  showLogin(info?: 'password-changed'): void {
    this.state.set({ status: 'loading' });
    this.session.setStatus('anonymous');
    void this.router.navigateByUrl('/login', info ? { replaceUrl: true, info } : { replaceUrl: true });
  }
}
