import { NgModule } from '@angular/core';
import { RouterModule, Routes } from '@angular/router';
import { HomeComponent } from './pages/home/home.component';
import { returningSessionGuard } from './session/returning-session.guard';

const routes: Routes = [
  { path: '', pathMatch: 'full', canActivate: [returningSessionGuard], component: HomeComponent, title: 'Monde de Dév' },
  {
    path: 'register',
    title: 'Inscription · MDD',
    canActivate: [returningSessionGuard],
    loadComponent: () => import('./pages/register/register.component').then(m => m.RegisterComponent),
  },
  {
    path: 'login',
    title: 'Se connecter · MDD',
    canActivate: [returningSessionGuard],
    loadComponent: () => import('./pages/login/login.component').then(m => m.LoginComponent),
  },
  {
    path: 'feed',
    title: 'Articles · MDD',
    loadComponent: () => import('./pages/feed/feed.component').then(m => m.FeedComponent),
  },
  {
    path: 'articles/new',
    title: 'Créer un article · MDD',
    loadComponent: () => import('./pages/articles/article-editor.component').then(m => m.ArticleEditorComponent),
  },
  {
    path: 'articles/:id',
    title: 'Article · MDD',
    loadComponent: () => import('./pages/articles/article-detail.component').then(m => m.ArticleDetailComponent),
  },
  {
    path: 'topics',
    title: 'Thèmes · MDD',
    loadComponent: () => import('./pages/topics/topics.component').then(m => m.TopicsComponent),
  },
  {
    path: 'profile',
    title: 'Profil · MDD',
    loadComponent: () => import('./pages/profile/profile.component').then(m => m.ProfileComponent),
  },
  { path: '**', redirectTo: '' },
];

@NgModule({
  imports: [RouterModule.forRoot(routes)],
  exports: [RouterModule],
})
export class AppRoutingModule {}
