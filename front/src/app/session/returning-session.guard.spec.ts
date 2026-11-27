import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router, UrlTree } from '@angular/router';
import { firstValueFrom, isObservable, of } from 'rxjs';
import { returningSessionGuard } from './returning-session.guard';
import { SessionStore } from './session.store';

describe('returningSessionGuard', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  function checkFreshSession(): Promise<boolean | UrlTree> {
    const result = TestBed.runInInjectionContext(returningSessionGuard);
    return firstValueFrom(isObservable(result) ? result : of(result));
  }

  it('uses an existing server session when the application is reopened', async () => {
    const pending = checkFreshSession();
    http.expectOne('/api/me').flush({ id: 1, username: 'alice', email: 'alice@example.test' });
    const target = await pending;
    expect(target instanceof UrlTree && TestBed.inject(Router).serializeUrl(target)).toBe('/topics');
    expect(TestBed.inject(SessionStore).status()).toBe('authenticated');
  });

  it('shows the login form when the server reports that the session expired', async () => {
    const pending = checkFreshSession();
    http.expectOne('/api/me').flush({}, { status: 401, statusText: 'Unauthorized' });
    expect(await pending).toBeTrue();
    expect(TestBed.inject(SessionStore).status()).toBe('anonymous');
  });
});
