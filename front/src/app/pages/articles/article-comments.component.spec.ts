import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ArticleCommentsComponent } from './article-comments.component';
import { ArticleDetail } from './articles.api';

describe('ArticleCommentsComponent', () => {
  let fixture: ComponentFixture<ArticleCommentsComponent>;
  let http: HttpTestingController;
  const article: ArticleDetail = { id: 12, title: 'Titre', body: 'Article', topic: { id: 1, name: 'Java' },
    author: { id: 5, username: 'alice' }, createdAt: '2026-11-20T12:00:00Z', comments: [], nextCommentCursor: null };

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [ArticleCommentsComponent], providers: [provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();
    fixture = TestBed.createComponent(ArticleCommentsComponent);
    fixture.componentRef.setInput('article', article);
    fixture.detectChanges();
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());

  it('validates before writing, prevents double submit and shows the persisted text as text', () => {
    const thread = fixture.componentInstance;
    for (const invalid of ['   ', '😀'.repeat(10_001)]) {
      thread.body.setValue(invalid);
      thread.send();
      expect(thread.body.invalid).toBe(true);
      http.expectNone('/api/csrf');
    }
    thread.body.setValue('  <em>Bonjour</em>  ');
    thread.send();
    thread.send();
    http.expectOne('/api/csrf').flush({ token: 'token' });
    const post = http.expectOne({ method: 'POST', url: '/api/articles/12/comments' });
    expect(post.request.body).toEqual({ body: '<em>Bonjour</em>' });
    expect(post.request.headers.get('X-CSRF-TOKEN')).toBe('token');
    post.flush({ id: 8, body: '<em>Bonjour</em>', author: { id: 4, username: 'bob' }, createdAt: article.createdAt });
    fixture.detectChanges();
    expect(thread.body.value).toBe('');
    expect(fixture.nativeElement.querySelector('li p').textContent).toBe('<em>Bonjour</em>');
    expect(fixture.nativeElement.querySelector('li em')).toBeNull();
    expect(fixture.nativeElement.querySelector('[role="status"]').textContent).toContain('publié');
  });

  it('preserves a failed draft and cancels the pending write when changing articles', () => {
    const thread = fixture.componentInstance;
    thread.body.setValue('Mon texte');
    thread.send();
    http.expectOne('/api/csrf').flush({ token: 'token' });
    http.expectOne('/api/articles/12/comments').flush({}, { status: 403, statusText: 'Forbidden' });
    expect(thread.body.value).toBe('Mon texte');
    expect(thread.sending()).toBe(false);
    thread.send();
    const token = http.expectOne('/api/csrf');
    fixture.componentRef.setInput('article', { ...article, id: 13 });
    fixture.detectChanges();
    expect(token.cancelled).toBe(true);
    expect(thread.body.value).toBe('');
    http.expectNone('/api/articles/13/comments');
  });

  it('changes discussion pages without losing a draft or retaining the previous comments', () => {
    const thread = fixture.componentInstance;
    fixture.componentRef.setInput('article', { ...article, nextCommentCursor: 42 });
    fixture.detectChanges();
    thread.body.setValue('Brouillon');
    thread.changePage(true);
    http.expectOne('/api/articles/12?afterComment=42').flush({ ...article, comments: [
      { id: 43, body: 'Suite', author: article.author, createdAt: article.createdAt },
    ] });
    expect(thread.comments().map(c => c.body)).toEqual(['Suite']);
    thread.changePage(false);
    http.expectOne('/api/articles/12').flush({ ...article, nextCommentCursor: 42 });
    expect(thread.comments()).toEqual([]);
    expect(thread.body.value).toBe('Brouillon');
  });

  it('notifies the detail page if the article or session disappeared', () => {
    const thread = fixture.componentInstance;
    const missing = jest.spyOn(thread.articleMissing, 'emit').mockReturnValue(undefined);
    const expired = jest.spyOn(thread.sessionExpired, 'emit').mockReturnValue(undefined);
    for (const status of [404, 401]) {
      thread.body.setValue('Texte');
      thread.send();
      http.expectOne('/api/csrf').flush({ token: 'token' });
      http.expectOne('/api/articles/12/comments').flush({}, { status, statusText: 'Error' });
    }
    expect(missing).toHaveBeenCalledTimes(1);
    expect(expired).toHaveBeenCalledTimes(1);
  });
});
