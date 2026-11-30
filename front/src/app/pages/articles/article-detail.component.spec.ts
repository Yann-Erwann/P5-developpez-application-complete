import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter, Router } from '@angular/router';
import { BehaviorSubject, of } from 'rxjs';
import { SessionStore } from '../../session/session.store';
import { ArticleDetailComponent } from './article-detail.component';

describe('ArticleDetailComponent', () => {
  it('returns to login when a private article is requested after session expiry', async () => {
    await TestBed.configureTestingModule({
      imports: [ArticleDetailComponent],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]),
        { provide: ActivatedRoute, useValue: { paramMap: of(convertToParamMap({ id: '2' })) } }],
    }).compileComponents();
    const navigate = jest.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
    const http = TestBed.inject(HttpTestingController);
    TestBed.inject(SessionStore).setStatus('authenticated');
    TestBed.createComponent(ArticleDetailComponent);
    http.expectOne('/api/articles/2').flush({}, { status: 401, statusText: 'Unauthorized' });
    expect(TestBed.inject(SessionStore).status()).toBe('anonymous');
    expect(navigate).toHaveBeenCalledTimes(1);
    expect(navigate).toHaveBeenCalledWith('/login', { replaceUrl: true });
    http.verify();
  });

  it('cancels stale reads, retries network errors and renders comments as text', async () => {
    const params = new BehaviorSubject(convertToParamMap({ id: '1' }));
    await TestBed.configureTestingModule({
      imports: [ArticleDetailComponent], providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]),
        { provide: ActivatedRoute, useValue: { paramMap: params } }],
    }).compileComponents();
    const fixture = TestBed.createComponent(ArticleDetailComponent);
    const http = TestBed.inject(HttpTestingController);
    const stale = http.expectOne('/api/articles/1');
    params.next(convertToParamMap({ id: '2' }));
    expect(stale.cancelled).toBe(true);
    http.expectOne('/api/articles/2').flush({}, { status: 503, statusText: 'Unavailable' });
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('[role="alert"]')).toBeTruthy();
    fixture.componentInstance.retry();
    const author = { id: 5, username: 'alice' }, createdAt = '2026-11-20T12:00:00Z';
    http.expectOne('/api/articles/2').flush({ id: 2, title: 'Test', body: 'Java', topic: { id: 3, name: 'Java' },
      author, createdAt, comments: [{ id: 4, body: '<em>Texte</em>', author, createdAt }] });
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('li p').textContent).toBe('<em>Texte</em>');
    expect(fixture.nativeElement.querySelector('li em')).toBeNull();
    params.next(convertToParamMap({ id: '3' }));
    http.expectOne('/api/articles/3').flush({}, { status: 404, statusText: 'Not Found' });
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('h1').textContent).toBe('Article introuvable');
    http.verify();
  });
});
