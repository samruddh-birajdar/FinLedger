import { Component, computed, inject } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { Auth } from './core/auth';

interface NavLink { path: string; label: string; icon: string; exact?: boolean }

/** Application shell: top navigation (different for customers and administrators) and the routed page. */
@Component({
  selector: 'app-root',
  imports: [RouterOutlet, RouterLink, RouterLinkActive],
  templateUrl: './app.html',
})
export class App {
  auth = inject(Auth);

  links = computed<NavLink[]>(() =>
    this.auth.isAdmin()
      ? [
          { path: '/admin', label: 'Overview', icon: 'panels-top-left', exact: true },
          { path: '/admin/users', label: 'Users', icon: 'users-round' },
          { path: '/admin/payments', label: 'Payments', icon: 'credit-card' },
          { path: '/admin/ledger', label: 'Ledger', icon: 'book-open' },
          { path: '/reconciliation', label: 'Reconciliation', icon: 'arrow-left-right' },
          { path: '/reports', label: 'Reports', icon: 'chart-no-axes-column' },
        ]
      : [
          { path: '/dashboard', label: 'Dashboard', icon: 'panels-top-left' },
          { path: '/payments', label: 'Payments', icon: 'credit-card' },
          { path: '/ledger', label: 'Ledger', icon: 'book-open' },
          { path: '/reports', label: 'Reports', icon: 'chart-no-axes-column' },
        ],
  );

  initials = computed(() =>
    (this.auth.user()?.fullName ?? '')
      .trim()
      .split(/\s+/)
      .slice(0, 2)
      .map((w) => w[0] ?? '')
      .join('')
      .toUpperCase(),
  );
}
