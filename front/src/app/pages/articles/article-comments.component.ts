import { HttpErrorResponse } from '@angular/common/http';
import { Component, DestroyRef, inject, Input, OnChanges, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { Subscription } from 'rxjs';
import { ArticleComment, ArticleDetail, ArticlesApi } from './articles.api';
import { publicationText } from './publication-text.validator';

@Component({
  selector: 'app-article-comments',
  standalone: true,
  imports: [ReactiveFormsModule],
  templateUrl: './article-comments.component.html',
  styleUrl: './article-comments.component.scss',
})
export class ArticleCommentsComponent implements OnChanges {
  @Input({ required: true }) article!: ArticleDetail;
  readonly sessionExpired = output<void>();
  readonly articleMissing = output<void>();
  readonly comments = signal<ArticleComment[]>([]);
  readonly body = new FormControl('', { nonNullable: true, validators: publicationText(10_000) });
  readonly sending = signal(false);
  readonly error = signal('');
  readonly confirmation = signal('');
  private readonly api = inject(ArticlesApi);
  private readonly destroyRef = inject(DestroyRef);
  private readonly dates = new Intl.DateTimeFormat('fr-FR', { dateStyle: 'long' });
  private request?: Subscription;

  ngOnChanges(): void {
    this.request?.unsubscribe();
    this.comments.set(this.article.comments);
    this.body.reset();
    this.sending.set(false);
    this.error.set('');
    this.confirmation.set('');
  }

  send(): void {
    if (this.sending()) return;
    this.body.markAsTouched();
    this.confirmation.set('');
    this.error.set('');
    if (this.body.invalid) return;
    this.sending.set(true);
    this.request = this.api.comment(this.article.id, this.body.value.trim()).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: saved => {
        this.comments.update(comments => [...comments, saved]);
        this.body.reset();
        this.sending.set(false);
        this.confirmation.set('Commentaire publié.');
      },
      error: (error: HttpErrorResponse) => {
        this.sending.set(false);
        if (error.status === 401) this.sessionExpired.emit();
        else if (error.status === 404) this.articleMissing.emit();
        else if (error.status === 0) this.error.set('Envoi non confirmé. Vérifiez la discussion avant de réessayer.');
        else this.error.set('Le commentaire n’a pas pu être envoyé. Votre texte est conservé.');
      },
    });
  }

  displayDate(value: string): string { return this.dates.format(new Date(value)); }
}
