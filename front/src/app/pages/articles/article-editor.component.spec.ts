import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { SessionStore } from '../../session/session.store';
import { ArticleEditorComponent } from './article-editor.component';

describe('ArticleEditorComponent', () => {
  let fixture: ComponentFixture<ArticleEditorComponent>;
  let http: HttpTestingController;
  const topic = { id: 7, name: 'Java', description: '', subscribed: false };

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [ArticleEditorComponent], providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();
    fixture = TestBed.createComponent(ArticleEditorComponent);
    http = TestBed.inject(HttpTestingController);
    fixture.detectChanges();
  });

  afterEach(() => http.verify());

  it('returns to login when the session expires while publishing', () => {
    http.expectOne('/api/topics').flush([topic]);
    const editor = fixture.componentInstance;
    const navigate = jest.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
    editor.form.setValue({ topicId: topic.id, title: 'Titre', body: 'Texte' });
    editor.submit();
    http.expectOne('/api/csrf').flush({ token: 'unit' });
    http.expectOne('/api/articles').flush({}, { status: 401, statusText: 'Unauthorized' });
    expect(TestBed.inject(SessionStore).status()).toBe('anonymous');
    expect(navigate).toHaveBeenCalledTimes(1);
    expect(navigate).toHaveBeenCalledWith('/login', { replaceUrl: true });
  });

  it('rejects blank and oversized text and submits only the three permitted fields once', () => {
    http.expectOne('/api/topics').flush([topic]);
    const editor = fixture.componentInstance;
    editor.form.setValue({ topicId: 7, title: '  ', body: 'x'.repeat(10_001) });
    editor.submit();
    expect(editor.form.invalid).toBe(true);
    http.expectNone('/api/csrf');
    editor.form.setValue({ topicId: 7, title: '😀'.repeat(255), body: ' texte ' });
    const open = jest.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    editor.submit();
    editor.submit();
    http.expectOne('/api/csrf').flush({ token: 'unit' });
    const write = http.expectOne({ method: 'POST', url: '/api/articles' });
    expect(write.request.headers.get('X-CSRF-TOKEN')).toBe('unit');
    expect(write.request.body).toEqual({ topicId: 7, title: '😀'.repeat(255), body: 'texte' });
    write.flush({ id: 12 }, { status: 201, statusText: 'Created' });
    expect(open).toHaveBeenCalledTimes(1);
    expect(open).toHaveBeenCalledWith(['/articles', 12], { replaceUrl: true });
  });

  it('keeps the draft and refreshes the catalogue when the selected topic disappears', () => {
    http.expectOne('/api/topics').flush([topic]);
    const editor = fixture.componentInstance;
    editor.form.setValue({ topicId: 7, title: 'Titre', body: 'Texte' });
    editor.submit();
    http.expectOne('/api/csrf').flush({ token: 'unit' });
    http.expectOne('/api/articles').flush({}, { status: 404, statusText: 'Not Found' });
    http.expectOne('/api/topics').flush([]);
    fixture.detectChanges();
    expect(editor.form.getRawValue()).toEqual({ topicId: null, title: 'Titre', body: 'Texte' });
    expect(fixture.nativeElement.querySelector('[role="status"]').textContent).toContain('Aucun thème');
    expect(editor.saving()).toBe(false);
  });
});
