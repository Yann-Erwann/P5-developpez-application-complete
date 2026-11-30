import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { SessionStore } from '../../session/session.store';
import { FeedComponent } from './feed.component';

describe('FeedComponent', () => {
  let fixture: ComponentFixture<FeedComponent>;
  let http: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [FeedComponent], providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(FeedComponent);
    fixture.detectChanges();
  });

  afterEach(() => http.verify());

  function request(order: string, page: number) {
    return http.expectOne(req => req.method === 'GET' && req.url === '/api/feed' &&
      req.params.get('order') === order && req.params.get('page') === String(page));
  }

  const article = { id: 1, title: 'Un article', excerpt: '<em>Bonjour</em>', author: { id: 1, username: 'alice' },
    topic: { id: 2, name: 'Java' }, createdAt: '2026-11-25T13:00:00Z' };

  it('shows the server page as text and resets pagination when the order changes', () => {
    request('desc', 0).flush({ items: [article], page: 0, size: 20, hasNext: true });
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('article p').textContent).toBe('<em>Bonjour</em>');
    expect(fixture.nativeElement.querySelector('article time').dateTime).toBe(article.createdAt);
    fixture.nativeElement.querySelector('.pages button:last-child').click();
    request('desc', 1).flush({ items: [], page: 1, size: 20, hasNext: false });
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('.pages button:first-child').disabled).toBe(false);
    fixture.nativeElement.querySelector('.sort').click();
    request('asc', 0).flush({ items: [], page: 0, size: 20, hasNext: false });
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('[role="status"]').textContent).toContain('Aucun article');
    expect(fixture.nativeElement.querySelector('.pages')).toBeNull();
  });

  it('retries a failed read and redirects after session expiry', () => {
    request('desc', 0).flush({}, { status: 503, statusText: 'Unavailable' });
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('[role="alert"]')).toBeTruthy();
    const navigate = jest.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
    fixture.nativeElement.querySelector('main > button').click();
    request('desc', 0).flush({}, { status: 401, statusText: 'Unauthorized' });
    expect(TestBed.inject(SessionStore).status()).toBe('anonymous');
    expect(navigate).toHaveBeenCalledTimes(1);
    expect(navigate).toHaveBeenCalledWith('/login', { replaceUrl: true });
  });
});
