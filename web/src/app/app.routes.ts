import { inject } from '@angular/core';
import { Routes } from '@angular/router';
import { Auth, adminGuard, authGuard, guestGuard } from './core/auth';
import { AdminLedgerPage } from './pages/admin-ledger';
import { AdminOverviewPage } from './pages/admin-overview';
import { DashboardPage } from './pages/dashboard';
import { LedgerPage } from './pages/ledger';
import { LoginPage, RegisterPage } from './pages/auth-pages';
import { PaymentDetailPage } from './pages/payment-detail';
import { PaymentsPage } from './pages/payments';
import { ProfilePage } from './pages/profile';
import { ReconciliationPage, RunPage } from './pages/reconciliation';
import { ReportsPage } from './pages/reports';
import { UsersPage } from './pages/users';

export const routes: Routes = [
  { path: 'login', component: LoginPage, canActivate: [guestGuard], title: 'Sign in · FinLedger' },
  { path: 'register', component: RegisterPage, canActivate: [guestGuard], title: 'Create account · FinLedger' },

  // Customer area
  { path: 'dashboard', component: DashboardPage, canActivate: [authGuard], title: 'Dashboard · FinLedger' },
  { path: 'payments', component: PaymentsPage, canActivate: [authGuard], title: 'Payments · FinLedger' },
  { path: 'payments/:id', component: PaymentDetailPage, canActivate: [authGuard], title: 'Payment · FinLedger' },
  { path: 'ledger', component: LedgerPage, canActivate: [authGuard], title: 'Ledger · FinLedger' },
  { path: 'reports', component: ReportsPage, canActivate: [authGuard], title: 'Reports · FinLedger' },
  { path: 'profile', component: ProfilePage, canActivate: [authGuard], title: 'Profile · FinLedger' },

  // Administration
  { path: 'admin', component: AdminOverviewPage, canActivate: [adminGuard], title: 'Overview · FinLedger' },
  { path: 'admin/users', component: UsersPage, canActivate: [adminGuard], title: 'Users · FinLedger' },
  { path: 'admin/payments', component: PaymentsPage, canActivate: [adminGuard], data: { admin: true }, title: 'All payments · FinLedger' },
  { path: 'admin/ledger', component: AdminLedgerPage, canActivate: [adminGuard], title: 'General ledger · FinLedger' },
  { path: 'reconciliation', component: ReconciliationPage, canActivate: [adminGuard], title: 'Reconciliation · FinLedger' },
  { path: 'reconciliation/:id', component: RunPage, canActivate: [adminGuard], title: 'Reconciliation run · FinLedger' },

  { path: '', pathMatch: 'full', redirectTo: () => inject(Auth).home() },
  { path: '**', redirectTo: '' },
];
