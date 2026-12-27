import { Component, inject, input, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { toApiError } from '../core/api';
import { Auth } from '../core/auth';

/** Mirrors the server rule in UserDtos.PASSWORD_RULE so users get feedback before submitting. */
export const PASSWORD_PATTERN = '^(?=.*[A-Za-z])(?=.*\\d).{8,72}$';

@Component({
  selector: 'app-login',
  imports: [FormsModule, RouterLink],
  templateUrl: './login.html',
})
export class LoginPage {
  private auth = inject(Auth);
  private router = inject(Router);
  returnUrl = input<string>();

  email = '';
  password = '';
  busy = signal(false);
  error = signal('');

  async submit() {
    if (this.busy()) return;
    this.busy.set(true);
    this.error.set('');
    try {
      await this.auth.login(this.email.trim(), this.password);
      const target = this.returnUrl();
      await this.router.navigateByUrl(target && target.startsWith('/') ? target : this.auth.home());
    } catch (e) {
      this.error.set(toApiError(e).message);
    } finally {
      this.busy.set(false);
    }
  }
}

@Component({
  selector: 'app-register',
  imports: [FormsModule, RouterLink],
  templateUrl: './register.html',
})
export class RegisterPage {
  private auth = inject(Auth);
  private router = inject(Router);
  readonly passwordPattern = PASSWORD_PATTERN;

  fullName = '';
  email = '';
  password = '';
  confirm = '';
  busy = signal(false);
  error = signal('');
  fields = signal<Record<string, string>>({});

  async submit() {
    if (this.busy()) return;
    if (this.password !== this.confirm) {
      this.fields.set({ confirm: 'Passwords do not match' });
      return;
    }
    this.busy.set(true);
    this.error.set('');
    this.fields.set({});
    try {
      await this.auth.register(this.email.trim(), this.fullName.trim(), this.password);
      await this.router.navigateByUrl('/dashboard');
    } catch (e) {
      const err = toApiError(e);
      this.error.set(err.message);
      this.fields.set(err.fields);
    } finally {
      this.busy.set(false);
    }
  }
}
