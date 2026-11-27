import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { HomeComponent } from './home.component';

describe('HomeComponent', () => {
  it('links to login and registration', async () => {
    await TestBed.configureTestingModule({
      imports: [HomeComponent], providers: [provideRouter([])],
    }).compileComponents();
    const fixture = TestBed.createComponent(HomeComponent);
    fixture.detectChanges();
    const links: HTMLAnchorElement[] = Array.from(fixture.nativeElement.querySelectorAll('nav a'));
    expect(links.map(link => [link.textContent, link.getAttribute('href')])).toEqual([
      ['Se connecter', '/login'], ['S’inscrire', '/register'],
    ]);
  });
});
