import { isDevMode } from '@angular/core';
import { Routes } from '@angular/router';
import {
  organizationGuard,
  passwordChangeGuard,
  readyGuard,
  settingsEntryGuard,
  settingsGuard,
} from './api/session.guards';
import { ShellLayout } from './shell/shell-layout';

const placeholder = () =>
  import('./placeholder/section-placeholder').then((m) => m.SectionPlaceholder);

export const routes: Routes = [
  // Public pages, outside the shell
  {
    path: 'ingresar',
    loadComponent: () => import('./auth/login-page').then((m) => m.LoginPage),
  },
  {
    path: 'recuperar',
    loadComponent: () => import('./auth/recover-page').then((m) => m.RecoverPage),
  },
  {
    path: 'restablecer',
    loadComponent: () => import('./auth/reset-page').then((m) => m.ResetPage),
  },
  {
    path: 'invitacion',
    loadComponent: () => import('./auth/invitation-page').then((m) => m.InvitationPage),
  },

  // Session steps, outside the shell
  {
    path: 'cambiar-contrasena',
    canActivate: [passwordChangeGuard],
    loadComponent: () => import('./session/change-password-page').then((m) => m.ChangePasswordPage),
  },
  {
    path: 'organizacion',
    canActivate: [organizationGuard],
    loadComponent: () => import('./session/organization-page').then((m) => m.OrganizationPage),
  },

  // Shell: only with a READY session
  {
    path: '',
    component: ShellLayout,
    canActivate: [readyGuard],
    children: [
      { path: '', pathMatch: 'full', redirectTo: 'bandeja' },
      {
        path: 'bandeja',
        loadComponent: () => import('./inbox/inbox-page').then((m) => m.InboxPage),
      },
      { path: 'contactos', loadComponent: placeholder, data: { title: 'Contactos' } },
      {
        path: 'reportes',
        loadComponent: () => import('./reports/reports-page').then((m) => m.ReportsPage),
      },
      { path: 'bot', loadComponent: placeholder, data: { title: 'Bot' } },
      // Development only: the shared components side by side
      ...(isDevMode()
        ? [
            {
              path: 'componentes',
              loadComponent: () =>
                import('./components/components-page').then((m) => m.ComponentsPage),
            },
          ]
        : []),
      {
        path: 'ajustes',
        children: [
          {
            path: '',
            pathMatch: 'full',
            canActivate: [settingsEntryGuard],
            loadComponent: placeholder,
            data: { title: 'Ajustes' },
          },
          {
            path: 'equipo',
            canActivate: [settingsGuard],
            loadComponent: () => import('./team/team-page').then((m) => m.TeamPage),
          },
          {
            path: 'estructura',
            canActivate: [settingsGuard],
            loadComponent: () => import('./structure/structure-page').then((m) => m.StructurePage),
          },
          {
            path: 'horarios',
            canActivate: [settingsGuard],
            loadComponent: () => import('./schedule/schedule-page').then((m) => m.SchedulePage),
          },
          {
            path: 'asistente',
            canActivate: [settingsGuard],
            loadComponent: () => import('./assistant/assistant-page').then((m) => m.AssistantPage),
          },
          {
            path: 'canales/:id',
            canActivate: [settingsGuard],
            loadComponent: () => import('./channel/channel-page').then((m) => m.ChannelPage),
          },
          {
            path: 'categorias',
            canActivate: [settingsGuard],
            loadComponent: () =>
              import('./insights-categories/categories-page').then((m) => m.CategoriesPage),
          },
        ],
      },
    ],
  },
  { path: '**', redirectTo: 'bandeja' },
];
