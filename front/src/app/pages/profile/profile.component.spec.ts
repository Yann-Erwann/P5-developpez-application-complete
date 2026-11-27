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
    expect(fixture.nativeElement.querySelector('dl')).toBeNull();
    http.expectOne('/api/topics?subscribed=true').flush([
      { id: 2, name: 'Java', description: '<em>Langage</em>', subscribed: true },
    ]);
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('dl').textContent).toContain(identity.email);
    expect(fixture.nativeElement.querySelector('article p').textContent).toBe('<em>Langage</em>');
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
    const navigate = spyOn(TestBed.inject(Router), 'navigateByUrl').and.resolveTo(true);
    http.expectOne('/api/me').flush(identity);
    http.expectOne('/api/topics?subscribed=true').flush({}, { status: 401, statusText: 'Unauthorized' });
    expect(navigate).toHaveBeenCalledWith('/login', { replaceUrl: true });
    expect(TestBed.inject(SessionStore).status()).toBe('anonymous');
    expect(fixture.nativeElement.textContent).not.toContain(identity.email);
  });
});
