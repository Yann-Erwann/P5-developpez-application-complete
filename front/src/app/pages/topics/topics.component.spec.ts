import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { SessionStore } from '../../session/session.store';
import { TopicsComponent } from './topics.component';

describe('TopicsComponent', () => {
  let fixture: ComponentFixture<TopicsComponent>;
  let http: HttpTestingController;
  let router: Router;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [TopicsComponent],
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
    router = TestBed.inject(Router);
    jest.spyOn(router, 'navigateByUrl').mockResolvedValue(true);
    fixture = TestBed.createComponent(TopicsComponent);
    fixture.detectChanges();
  });

  afterEach(() => http.verify());

  it('shows the two subscription states supplied by the server', () => {
    expect(fixture.nativeElement.querySelector('[role="status"]').textContent).toContain('Chargement');
    http.expectOne({ url: '/api/topics', method: 'GET' }).flush([
      { id: 7, name: 'Java', description: '<em>Texte</em>', subscribed: true },
      { id: 8, name: 'Web', description: 'Clients HTTP', subscribed: false },
    ]);
    fixture.detectChanges();
    const cards: NodeListOf<HTMLElement> = fixture.nativeElement.querySelectorAll('article');
    expect(cards.length).toBe(2);
    expect(cards[0].textContent).toContain('Déjà abonné');
    expect(cards[0].querySelector('p')?.textContent).toBe('<em>Texte</em>');
    expect(cards[1].textContent).toContain('S’abonner');
    expect(cards[0].querySelector('button')?.disabled).toBe(true);
    expect(TestBed.inject(SessionStore).status()).toBe('authenticated');
  });

  it('sends one CSRF-protected subscription and confirms it only after success', () => {
    http.expectOne('/api/topics').flush([{ id: 8, name: 'Web', description: 'Clients HTTP', subscribed: false }]);
    fixture.detectChanges();
    const button: HTMLButtonElement = fixture.nativeElement.querySelector('article button');
    button.click();
    button.click();
    http.expectOne('/api/csrf').flush({ token: 'write-token' });
    const request = http.expectOne({ url: '/api/me/subscriptions/8', method: 'PUT' });
    expect(request.request.headers.get('X-CSRF-TOKEN')).toBe('write-token');
    expect(request.request.body).toBeNull();
    expect(fixture.componentInstance.topics()[0].subscribed).toBe(false);
    request.flush(null, { status: 204, statusText: 'No Content' });
    fixture.detectChanges();
    expect(button.disabled).toBe(true);
    expect(button.textContent).toContain('Déjà abonné');
    expect(fixture.nativeElement.querySelector('[role="status"]').textContent).toContain('Web');
  });

  it('keeps a failed subscription available for retry and redirects an expired session', () => {
    http.expectOne('/api/topics').flush([{ id: 8, name: 'Web', description: '', subscribed: false }]);
    fixture.detectChanges();
    const button: HTMLButtonElement = fixture.nativeElement.querySelector('article button');
    button.click();
    http.expectOne('/api/csrf').flush({ token: 'first' });
    http.expectOne('/api/me/subscriptions/8').flush({}, { status: 503, statusText: 'Unavailable' });
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('article [role="alert"]').textContent).toContain('réessayer');
    expect(button.disabled).toBe(false);
    button.click();
    http.expectOne('/api/csrf').flush({ token: 'next' });
    http.expectOne('/api/me/subscriptions/8').flush({}, { status: 401, statusText: 'Unauthorized' });
    expect(router.navigateByUrl).toHaveBeenCalledWith('/login', { replaceUrl: true });
  });

  it('distinguishes a server failure from an empty catalog after retry', () => {
    http.expectOne('/api/topics').flush({}, { status: 503, statusText: 'Unavailable' });
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('[role="alert"]').textContent).toContain('chargés');
    fixture.nativeElement.querySelector('main button').click();
    http.expectOne('/api/topics').flush([]);
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('[role="status"]').textContent).toContain('Aucun thème');
  });

  it('redirects to login when the session is missing or expired', () => {
    http.expectOne('/api/topics').flush({}, { status: 401, statusText: 'Unauthorized' });
    expect(router.navigateByUrl).toHaveBeenCalledTimes(1);
    expect(router.navigateByUrl).toHaveBeenCalledWith('/login', { replaceUrl: true });
    expect(TestBed.inject(SessionStore).status()).toBe('anonymous');
  });

  it('clears personalized data after revoking the session', () => {
    http.expectOne('/api/topics').flush([
      { id: 7, name: 'Java', description: 'Langage', subscribed: true },
    ]);
    // jsdom does not implement the native dialog close operation.
    const menu: HTMLDialogElement = fixture.nativeElement.querySelector('#navigation-menu');
    menu.close = jest.fn();
    fixture.nativeElement.querySelector('.desktop-nav .logout').click();
    http.expectOne('/api/csrf').flush({ token: 'current-session-token' });
    const logout = http.expectOne({ url: '/api/session', method: 'DELETE' });
    expect(logout.request.headers.get('X-CSRF-TOKEN')).toBe('current-session-token');
    logout.flush(null, { status: 204, statusText: 'No Content' });
    http.expectOne('/api/csrf').flush({ token: 'new-token' });
    expect(fixture.componentInstance.topics()).toEqual([]);
    expect(TestBed.inject(SessionStore).status()).toBe('anonymous');
    expect(router.navigateByUrl).toHaveBeenCalledTimes(1);
    expect(router.navigateByUrl).toHaveBeenCalledWith('/login', { replaceUrl: true });
  });
});
