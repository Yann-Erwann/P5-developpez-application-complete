import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { RegisterComponent } from './register.component';

describe('RegisterComponent', () => {
  let fixture: ComponentFixture<RegisterComponent>;
  let http: HttpTestingController;
  let router: Router;
  const account = { username: '\u00a0Alice@MDD\u001e', email: 'alice@example.test', password: ' TrèsBien8! ' };

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [RegisterComponent],
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
    router = TestBed.inject(Router);
    jest.spyOn(router, 'navigateByUrl').mockResolvedValue(true);
    fixture = TestBed.createComponent(RegisterComponent);
    fixture.detectChanges();
  });
  afterEach(() => http.verify());

  it('shows field errors and focuses the first invalid field on submit', () => {
    const page = fixture.componentInstance;
    page.form.setValue({ username: '  ', email: 'invalide', password: 'faible' });
    page.submit();
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelectorAll('[aria-invalid="true"]').length).toBe(3);
    expect(document.activeElement).toBe(fixture.nativeElement.querySelector('#username'));
    http.expectNone('/api/csrf');
  });

  it('requires eight code points with a digit, lowercase, uppercase and punctuation or symbol', () => {
    const password = fixture.componentInstance.form.controls.password;
    for (const invalid of ['Abcde1🦊', 'ABCDEFG8!', 'abcdefg8!', 'Abcdefgh!', 'Abcdefg8 ', 'a'.repeat(1024) + 'A1!']) {
      password.setValue(invalid);
      expect(password.invalid).toBe(true);
    }
    password.setValue('Éfrançais٢🔒');
    expect(password.valid).toBe(true);
  });

  it('accepts Unicode usernames up to 64 code points', () => {
    const username = fixture.componentInstance.form.controls.username;
    username.setValue('ليلى');
    expect(username.valid).toBe(true);
    username.setValue('🦊'.repeat(64));
    expect(username.valid).toBe(true);
    for (const invalid of ['🦊'.repeat(65), 'nom\u0000invalide', 'pseudo\u202e', 'pseudo\u2066']) {
      username.setValue(invalid);
      expect(username.invalid).toBe(true);
    }
  });

  it('posts once with CSRF and opens login after creation without submitting credentials to login', () => {
    const page = fixture.componentInstance;
    page.form.setValue({ ...account, email: '\ufeff' + account.email });
    page.submit();
    page.submit();
    http.expectOne({ method: 'GET', url: '/api/csrf' }).flush({ token: 'anonymous' });
    const request = http.expectOne({ method: 'POST', url: '/api/users' });
    expect(request.request.headers.get('X-CSRF-TOKEN')).toBe('anonymous');
    expect(request.request.body).toEqual({ ...account, username: 'Alice@MDD' });
    request.flush({ id: 7, username: 'Alice@MDD' }, { status: 201, statusText: 'Created' });
    expect(page.form.controls.password.value).toBe('');
    expect(router.navigateByUrl).toHaveBeenCalledTimes(1);
    expect(router.navigateByUrl).toHaveBeenCalledWith('/login', { replaceUrl: true, info: 'account-created' });
    http.expectNone('/api/session');
  });

  it('reports conflicts without revealing the identifier, allows retry and obtains a new token', () => {
    const page = fixture.componentInstance;
    page.form.setValue(account);
    page.submit();
    http.expectOne('/api/csrf').flush({ token: 'first-token' });
    http.expectOne('/api/users').flush({ detail: 'private server detail' }, { status: 409, statusText: 'Conflict' });
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('[role="alert"]').textContent).toBe(
      'Ce nom d’utilisateur ou cette adresse e-mail est déjà utilisé.',
    );
    expect(page.busy()).toBe(false);
    expect(router.navigateByUrl).not.toHaveBeenCalled();
    page.form.controls.username.setValue('Other');
    page.submit();
    http.expectOne('/api/csrf').flush({ token: 'new-token' });
    const retry = http.expectOne('/api/users');
    expect(retry.request.headers.get('X-CSRF-TOKEN')).toBe('new-token');
    retry.flush({}, { status: 400, statusText: 'Bad Request' });
    expect(page.error()).toContain('Vérifiez les informations');
  });

  it('allows retry after a network failure and cancels a pending request on navigation', () => {
    const page = fixture.componentInstance;
    page.form.setValue(account);
    page.submit();
    http.expectOne('/api/csrf').error(new ProgressEvent('error'));
    expect(page.error()).toContain('Veuillez réessayer');
    page.submit();
    const pending = http.expectOne('/api/csrf');
    fixture.destroy();
    expect(pending.cancelled).toBe(true);
    http.expectNone('/api/users');
  });

  it('shows the exact retry delay or a generic message when the header is unusable', () => {
    const page = fixture.componentInstance;
    page.form.setValue(account);
    const cases = [
      ['300', 'Réessayez dans 5 minutes.'],
      ['60', 'Réessayez dans 1 minute.'],
      ['61', 'Réessayez dans 61 secondes.'],
      ['59', 'Réessayez dans 59 secondes.'],
      ['1', 'Réessayez dans 1 seconde.'],
      ['1.5', 'Patientez un moment'],
      ['0', 'Patientez un moment'],
      [null, 'Patientez un moment'],
    ] as const;
    for (const [header, message] of cases) {
      page.submit();
      http.expectOne('/api/csrf').flush({ token: 'valid' });
      http.expectOne('/api/users').flush({}, {
        status: 429, statusText: 'Too Many Requests', headers: header ? { 'Retry-After': header } : undefined,
      });
      expect(page.error()).toContain(message);
    }
    expect(router.navigateByUrl).not.toHaveBeenCalled();
  });
});
