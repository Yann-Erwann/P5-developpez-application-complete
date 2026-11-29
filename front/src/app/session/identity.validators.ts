import { AbstractControl, ValidationErrors } from '@angular/forms';

/** Retire aux extrémités les espaces Unicode et les quatre séparateurs de contrôle reconnus en Java. */
export function trimIdentifier(value: string): string {
  return value.replace(/^[\s\u001c-\u001f]+|[\s\u001c-\u001f]+$/gu, '');
}

/** Valide un pseudo non vide de 64 points de code au plus et écarte les caractères de contrôle interdits. */
export function usernameValidator(control: AbstractControl<string>): ValidationErrors | null {
  const username = trimIdentifier(control.value);
  return username && [...username].length <= 64 && !/[\p{Cc}\p{Cs}\p{Bidi_Control}\u206a-\u206f]/u.test(username)
    ? null : { username: true };
}

/** Vérifie la complexité et la longueur d'un mot de passe renseigné. Le formulaire décide si le champ est obligatoire. */
export function passwordValidator({ value }: AbstractControl<string>): ValidationErrors | null {
  if (!value) return null;
  return [...value].length >= 8 && value.length <= 1024 && !/\p{Cs}/u.test(value)
    && /\p{Lu}/u.test(value) && /\p{Ll}/u.test(value) && /\p{Nd}/u.test(value)
    && /[\p{P}\p{S}]/u.test(value) ? null : { password: true };
}
