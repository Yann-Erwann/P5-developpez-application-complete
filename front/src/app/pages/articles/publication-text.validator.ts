import { ValidatorFn } from '@angular/forms';

/**
 * Exige un texte non vide après retrait des espaces aux extrémités.
 * @param limit - Nombre maximal de points de code Unicode dans le texte ainsi obtenu.
 */
export function publicationText(limit: number): ValidatorFn {
  return control => {
    const text = control.value.trim();
    if (!text) return { required: true };
    return Array.from(text).length > limit ? { maxlength: true } : null;
  };
}
