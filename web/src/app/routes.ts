import { inject } from '@angular/core';
import { CanActivateFn, Router, Routes } from '@angular/router';
import { Role } from './api';
import { Session } from './session';

/** The bank checks every request; this only spares people a page they could not use. */
const only = (role: Role): CanActivateFn => () => {
  const who = inject(Session).who();
  return who?.role === role || inject(Router).parseUrl(who ? home(who.role) : '/sign-in');
};

export const home = (role: Role) => role === 'OPERATOR' ? '/operations' : '/accounts';

export const routes: Routes = [
  { path: 'sign-in', loadComponent: () => import('./sign-in') },
  { path: 'accounts', canActivate: [only('CUSTOMER')], loadComponent: () => import('./accounts') },
  { path: 'pay', canActivate: [only('CUSTOMER')], loadComponent: () => import('./pay') },
  { path: 'history', canActivate: [only('CUSTOMER')], loadComponent: () => import('./history') },
  { path: 'operations', canActivate: [only('OPERATOR')], loadComponent: () => import('./operations') },
  { path: '**', redirectTo: 'accounts' },
];
