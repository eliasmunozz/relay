import { Routes } from '@angular/router';
import { platformGuard } from './api/auth.guard';
import { PlatformShell } from './shell/platform-shell';

export const routes: Routes = [
  {
    path: 'ingresar',
    loadComponent: () => import('./login/login-page').then((m) => m.LoginPage),
  },
  {
    path: '',
    component: PlatformShell,
    canActivate: [platformGuard],
    children: [
      { path: '', pathMatch: 'full', redirectTo: 'organizaciones' },
      {
        path: 'organizaciones',
        loadComponent: () =>
          import('./organizations/organizations-page').then((m) => m.OrganizationsPage),
      },
      {
        path: 'organizaciones/nueva',
        loadComponent: () =>
          import('./organizations/new-organization-page').then((m) => m.NewOrganizationPage),
      },
      {
        path: 'organizaciones/:id',
        loadComponent: () =>
          import('./organizations/organization-detail-page').then((m) => m.OrganizationDetailPage),
      },
    ],
  },
  { path: '**', redirectTo: 'organizaciones' },
];
