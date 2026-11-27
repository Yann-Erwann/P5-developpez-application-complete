import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { SessionStore } from './session.store';

describe('SessionStore', () => {
  it('uses the rotated token and recovers from a stale token in another tab', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    const session = TestBed.inject(SessionStore);
    const http = TestBed.inject(HttpTestingController);

    session.login({ identifier: 'Alice', password: 'test-password' }).subscribe();
    http.expectOne('/api/csrf').flush({ token: 'anonymous' });
    http.expectOne('/api/session').flush(null, { status: 204, statusText: 'No Content' });
    http.expectOne('/api/csrf').flush({ token: 'after-login' });

    const rejected = jasmine.createSpy('rejected');
    session.logout().subscribe({ error: rejected });
    const expired = http.expectOne({ method: 'DELETE', url: '/api/session' });
    expect(expired.request.headers.get('X-CSRF-TOKEN')).toBe('after-login');
    expired.flush({}, { status: 403, statusText: 'Forbidden' });
    expect(rejected).toHaveBeenCalled();
    expect(session.status()).toBe('authenticated');

    session.logout().subscribe();
    http.expectOne('/api/csrf').flush({ token: 'refreshed' });
    const retry = http.expectOne({ method: 'DELETE', url: '/api/session' });
    expect(retry.request.headers.get('X-CSRF-TOKEN')).toBe('refreshed');
    retry.flush(null, { status: 204, statusText: 'No Content' });
    http.expectOne('/api/csrf').flush({ token: 'after-logout' });
    expect(session.status()).toBe('anonymous');
    http.verify();
  });
});
