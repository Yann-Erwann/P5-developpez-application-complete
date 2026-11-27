import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { SessionStore } from '../../session/session.store';
import { LoginComponent } from './login.component';

describe('LoginComponent', () => {
  let fixture: ComponentFixture<LoginComponent>;
  let http: HttpTestingController;
  let navigate: jasmine.Spy;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [LoginComponent],
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
    navigate = spyOn(TestBed.inject(Router), 'navigateByUrl').and.resolveTo(true);
    fixture = TestBed.createComponent(LoginComponent);
    fixture.detectChanges();
  });

  afterEach(() => http.verify());

  it('validates both fields before contacting the server', () => {
    fixture.componentInstance.submit();
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelectorAll('[aria-invalid="true"]').length).toBe(2);
    http.expectNone('/api/csrf');
  });

  it('posts the credentials with CSRF once and refreshes the token after login', () => {
    const page = fixture.componentInstance;
    page.form.setValue({ identifier: ' Alice ', password: '  valid password ' });
    page.submit();
    page.submit();
    http.expectOne('/api/csrf').flush({ token: 'anonymous-token' });
    const login = http.expectOne({ method: 'POST', url: '/api/session' });
    expect(login.request.headers.get('X-CSRF-TOKEN')).toBe('anonymous-token');
    expect(login.request.body).toEqual({ identifier: 'Alice', password: '  valid password ' });
    login.flush(null, { status: 204, statusText: 'No Content' });
    http.expectOne('/api/csrf').flush({ token: 'session-token' });
    expect(TestBed.inject(SessionStore).status()).toBe('authenticated');
    expect(navigate).toHaveBeenCalledOnceWith('/topics', { replaceUrl: true });
    expect(page.busy()).toBeFalse();
  });

  it('displays a generic error and allows another attempt on 401', () => {
    const page = fixture.componentInstance;
    page.form.setValue({ identifier: 'Alice', password: 'incorrect' });
    page.submit();
    http.expectOne('/api/csrf').flush({ token: 'token' });
    http.expectOne('/api/session').flush({}, { status: 401, statusText: 'Unauthorized' });
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('[role="alert"]').textContent).toContain('incorrect');
    expect(page.busy()).toBeFalse();
    expect(navigate).not.toHaveBeenCalled();
  });
});
