import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { SessionStore } from '../../session/session.store';
import { ProfileComponent } from './profile.component';

describe('ProfileComponent', () => {
  const identity = { id: 1, username: 'Camille', email: 'camille@example.test' };
  let fixture: ComponentFixture<ProfileComponent>;
  let http: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [ProfileComponent],
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(ProfileComponent);
    fixture.detectChanges();
  });

  afterEach(() => http.verify());

  it('displays the identity and followed topics as text once both responses arrive', () => {
    http.expectOne('/api/me').flush(identity);
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('form')).toBeNull();
    http.expectOne('/api/topics?subscribed=true').flush([
      { id: 2, name: 'Java', description: '<em>Langage</em>', subscribed: true },
    ]);
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('#profile-email').value).toBe(identity.email);
    expect(fixture.nativeElement.querySelector('article p').textContent).toBe('<em>Langage</em>');
  });

  function loadProfile() {
    http.expectOne('/api/me').flush(identity);
    http.expectOne('/api/topics?subscribed=true').flush([]);
    fixture.detectChanges();
    return fixture.componentInstance;
  }

  it('saves only changed fields, prevents double submits and displays the canonical profile', () => {
    const profile = loadProfile();
    profile.form.controls.username.setValue(' Nouveau ');
    profile.save();
    profile.save();
    http.expectOne('/api/csrf').flush({ token: 'session-token' });
    const request = http.expectOne({ method: 'PATCH', url: '/api/me' });
    expect(request.request.headers.get('X-CSRF-TOKEN')).toBe('session-token');
    expect(request.request.body).toEqual({ username: 'Nouveau' });
    request.flush({ ...identity, username: 'Nouveau' });
    expect(profile.form.controls.username.value).toBe('Nouveau');
    expect(profile.feedback()).toContain('sauvegardé');
    profile.save();
    http.expectNone('/api/csrf');
  });

  it('retains the new identifier after a conflict and redirects if the session expires before retry', () => {
    const profile = loadProfile();
    const navigate = jest.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
    profile.form.controls.email.setValue('duplicate@example.test');
    profile.save();
    http.expectOne('/api/csrf').flush({ token: 'first' });
    http.expectOne('/api/me').flush({}, { status: 409, statusText: 'Conflict' });
    expect(profile.error()).toContain('déjà utilisé');
    expect(profile.form.controls.email.value).toBe('duplicate@example.test');
    profile.save();
    http.expectOne('/api/csrf').flush({ token: 'next' });
    http.expectOne('/api/me').flush({}, { status: 401, statusText: 'Unauthorized' });
    expect(navigate).toHaveBeenCalledWith('/login', { replaceUrl: true });
    expect(TestBed.inject(SessionStore).status()).toBe('anonymous');
  });

  it('validates password changes and requires login after rotation', () => {
    const profile = loadProfile();
    const navigate = jest.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
    profile.form.patchValue({ newPassword: 'court' });
    profile.save();
    http.expectNone('/api/csrf');
    profile.form.patchValue({ newPassword: 'Nouveau3!', currentPassword: 'Ancien66!' });
    profile.save();
    http.expectOne('/api/csrf').flush({ token: 'first' });
    http.expectOne('/api/me').flush({}, { status: 422, statusText: 'Invalid' });
    expect(profile.error()).toContain('actuel');
    profile.save();
    http.expectOne('/api/csrf').flush({ token: 'second' });
    const request = http.expectOne('/api/me');
    expect(request.request.body).toEqual({ newPassword: 'Nouveau3!', currentPassword: 'Ancien66!' });
    request.flush(identity);
    expect(profile.form.controls.newPassword.value).toBe('');
    expect(profile.state()).toEqual({ status: 'loading' });
    expect(TestBed.inject(SessionStore).status()).toBe('anonymous');
    expect(navigate).toHaveBeenCalledWith('/login', { replaceUrl: true, info: 'password-changed' });
  });

  it('keeps the subscription on error and removes only that card after a successful retry', () => {
    http.expectOne('/api/me').flush(identity);
    http.expectOne('/api/topics?subscribed=true').flush([
      { id: 1, name: 'Java', description: '', subscribed: true },
      { id: 2, name: 'Web', description: '', subscribed: true },
    ]);
    fixture.detectChanges();
    const profile = fixture.componentInstance;
    profile.form.controls.username.setValue('Nouveau');
    const button: HTMLButtonElement = fixture.nativeElement.querySelector('article button');
    button.click();
    http.expectOne('/api/csrf').flush({ token: 'first' });
    http.expectOne('/api/me/subscriptions/1').flush({}, { status: 404, statusText: 'Not Found' });
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('article [role="alert"]').textContent).toContain('plus disponible');
    expect(fixture.nativeElement.querySelectorAll('article').length).toBe(2);

    profile.save();
    http.expectOne('/api/csrf').flush({ token: 'save' });
    const save = http.expectOne({ url: '/api/me', method: 'PATCH' });
    button.click();
    http.expectOne('/api/csrf').flush({ token: 'remove' });
    const remove = http.expectOne({ url: '/api/me/subscriptions/1', method: 'DELETE' });
    expect(remove.request.headers.get('X-CSRF-TOKEN')).toBe('remove');
    expect(remove.request.body).toBeNull();
    remove.flush(null, { status: 204, statusText: 'No Content' });
    save.flush({ ...identity, username: 'Nouveau' });
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelectorAll('article').length).toBe(1);
    expect(fixture.nativeElement.querySelector('article h3').textContent).toBe('Web');
    expect(profile.form.controls.username.value).toBe('Nouveau');
  });

  it('clears incomplete data on failure and fetches both resources again on retry', () => {
    http.expectOne('/api/me').flush(identity);
    http.expectOne('/api/topics?subscribed=true').flush({}, { status: 503, statusText: 'Unavailable' });
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('[role="alert"]')).not.toBeNull();
    expect(fixture.nativeElement.textContent).not.toContain(identity.email);
    fixture.nativeElement.querySelector('main button').click();
    http.expectOne('/api/me').flush(identity);
    http.expectOne('/api/topics?subscribed=true').flush([]);
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('section [role="status"]').textContent).toContain('aucun thème');
  });

  it('redirects an expired session even when its identity request already succeeded', () => {
    const navigate = jest.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
    http.expectOne('/api/me').flush(identity);
    http.expectOne('/api/topics?subscribed=true').flush({}, { status: 401, statusText: 'Unauthorized' });
    expect(navigate).toHaveBeenCalledWith('/login', { replaceUrl: true });
    expect(TestBed.inject(SessionStore).status()).toBe('anonymous');
    expect(fixture.nativeElement.textContent).not.toContain(identity.email);
  });
});
