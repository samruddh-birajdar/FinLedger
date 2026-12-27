import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { Injectable, computed, inject, signal } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { catchError, throwError } from 'rxjs';
import { Api } from './api';
import { User } from './models';

/** Holds the signed-in user. The session itself is an HttpOnly cookie that JavaScript cannot read. */
@Injectable({ providedIn: 'root' })
export class Auth {
  private api = inject(Api);
  private router = inject(Router);

  readonly user = signal<User | null>(null);
  readonly isAdmin = computed(() => this.user()?.role === 'ADMIN');

  /** Runs once at start-up: fetch the CSRF cookie, then restore the session if one exists. */
  async init() {
    try {
      await this.api.csrf();
      this.user.set(await this.api.me());
    } catch {
      this.user.set(null);
    }
  }

  async login(email: string, password: string) {
    this.user.set(await this.api.login(email, password));
  }

  async register(email: string, fullName: string, password: string) {
    this.user.set(await this.api.register({ email, fullName, password }));
  }

  async logout() {
    try {
      await this.api.logout();
    } finally {
      this.signedOut();
      await this.api.csrf().catch(() => undefined);
    }
  }

  signedOut() {
    this.user.set(null);
    this.router.navigate(['/login']);
  }

  home() {
    return this.isAdmin() ? '/admin' : '/dashboard';
  }
}

/** Route guard: signed-in users only. */
export const authGuard: CanActivateFn = (_route, state) => {
  const auth = inject(Auth);
  return auth.user() ? true : inject(Router).createUrlTree(['/login'], { queryParams: { returnUrl: state.url } });
};

/** Route guard: administrators only (the API enforces this too). */
export const adminGuard: CanActivateFn = () => {
  const auth = inject(Auth);
  if (!auth.user()) return inject(Router).createUrlTree(['/login']);
  return auth.isAdmin() ? true : inject(Router).createUrlTree(['/dashboard']);
};

/** Route guard: only for visitors who are not signed in (login and register pages). */
export const guestGuard: CanActivateFn = () => {
  const auth = inject(Auth);
  return auth.user() ? inject(Router).createUrlTree([auth.home()]) : true;
};

/** If the session expires, any API call returns 401: forget the user and show the login page. */
export const sessionInterceptor: HttpInterceptorFn = (req, next) => {
  const auth = inject(Auth);
  return next(req).pipe(
    catchError((error: unknown) => {
      const authCall = req.url.startsWith('/api/auth/');
      if (error instanceof HttpErrorResponse && error.status === 401 && !authCall && auth.user()) {
        auth.signedOut();
      }
      return throwError(() => error);
    }),
  );
};
