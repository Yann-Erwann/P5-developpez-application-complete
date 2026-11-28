import { ValidatorFn } from '@angular/forms';

export function publicationText(limit: number): ValidatorFn {
  return control => {
    const text = control.value.trim();
    if (!text) return { required: true };
    return Array.from(text).length > limit ? { maxlength: true } : null;
  };
}
