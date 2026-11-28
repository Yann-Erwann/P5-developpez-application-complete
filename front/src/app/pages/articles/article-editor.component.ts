import { HttpErrorResponse } from '@angular/common/http';
import { Component, DestroyRef, inject, OnInit, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule, ValidatorFn, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { PrivateNavigationComponent } from '../../navigation/private-navigation.component';
import { SessionStore } from '../../session/session.store';
import { Topic, TopicsApi } from '../topics/topics.api';
import { ArticlesApi } from './articles.api';

function articleText(limit: number): ValidatorFn {
  return control => {
    const text = control.value.trim();
    if (!text) return { required: true };
    return Array.from(text).length > limit ? { maxlength: true } : null;
  };
}

@Component({
  standalone: true,
  imports: [PrivateNavigationComponent, ReactiveFormsModule, RouterLink],
  templateUrl: './article-editor.component.html',
  styleUrl: './articles.component.scss',
})
export class ArticleEditorComponent implements OnInit {
  private readonly topicsApi = inject(TopicsApi);
  private readonly articles = inject(ArticlesApi);
  private readonly session = inject(SessionStore);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);
  readonly topics = signal<Topic[]>([]);
  readonly loading = signal(true);
  readonly loadFailed = signal(false);
  readonly saving = signal(false);
  readonly error = signal('');
  readonly form = new FormGroup({
    topicId: new FormControl<number | null>(null, Validators.required),
    title: new FormControl('', { nonNullable: true, validators: articleText(255) }),
    body: new FormControl('', { nonNullable: true, validators: articleText(10_000) }),
  });

  ngOnInit(): void { this.loadTopics(); }

  loadTopics(): void {
    this.loading.set(true);
    this.loadFailed.set(false);
    this.topicsApi.list().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: topics => {
        this.session.setStatus('authenticated');
        this.topics.set(topics);
        this.loading.set(false);
      },
      error: (error: HttpErrorResponse) => {
        this.loading.set(false);
        if (error.status === 401) this.showLogin();
        else this.loadFailed.set(true);
      },
    });
  }

  submit(): void {
    if (this.saving() || this.loading() || this.loadFailed()) return;
    this.form.markAllAsTouched();
    const { topicId, title, body } = this.form.getRawValue();
    if (this.form.invalid || topicId === null) return;
    this.saving.set(true);
    this.error.set('');
    this.articles.publish({ topicId, title: title.trim(), body: body.trim() }).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: result => { void this.router.navigate(['/articles', result.id], { replaceUrl: true }); },
      error: (error: HttpErrorResponse) => {
        this.saving.set(false);
        if (error.status === 401) this.showLogin();
        else if (error.status === 404) {
          this.error.set('Ce thème est indisponible. Sélectionnez un autre thème.');
          this.form.controls.topicId.reset();
          this.loadTopics();
        } else this.error.set('Publication impossible. Vérifiez les champs et réessayez.');
      },
    });
  }

  showLogin(): void {
    this.session.setStatus('anonymous');
    void this.router.navigateByUrl('/login', { replaceUrl: true });
  }
}
