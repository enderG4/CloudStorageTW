import { Routes } from '@angular/router';
import { authGuard } from './core/auth.guard';

export const routes: Routes = [
  {
    path: 'login',
    loadComponent: () => import('./pages/login/login.page').then((component) => component.LoginPage)
  },
  {
    path: 'drive',
    canActivate: [authGuard],
    loadComponent: () => import('./pages/drive/drive.page').then((component) => component.DrivePage)
  },
  {
    path: 'trash',
    canActivate: [authGuard],
    loadComponent: () => import('./pages/trash/trash.page').then((component) => component.TrashPage)
  },
  {
    path: 'shares',
    canActivate: [authGuard],
    loadComponent: () => import('./pages/shares/shares.page').then((component) => component.SharesPage)
  },
  {
    path: 'share/:token',
    canActivate: [authGuard],
    loadComponent: () => import('./pages/shared/shared.page').then((component) => component.SharedPage)
  },
  { path: '', pathMatch: 'full', redirectTo: 'drive' },
  { path: '**', redirectTo: 'drive' }
];
