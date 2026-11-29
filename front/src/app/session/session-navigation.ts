import { inject, Injectable } from '@angular/core';
import { Router } from '@angular/router';
import { SessionStore } from './session.store';

/** Coordonne le retour à la connexion lorsqu'un écran privé perd sa session. */
@Injectable({ providedIn: 'root' })
export class SessionNavigation {
  private readonly session = inject(SessionStore);
  private readonly router = inject(Router);

  /**
   * Marque la session comme anonyme avant de remplacer l'écran privé dans l'historique.
   * @param info - Motif facultatif affiché sur l'écran de connexion après un changement de mot de passe.
   */
  redirectToLogin(info?: 'password-changed'): void {
    this.session.setStatus('anonymous');
    void this.router.navigateByUrl('/login', info ? { replaceUrl: true, info } : { replaceUrl: true });
  }
}
