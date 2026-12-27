import { Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Api, toApiError } from '../core/api';
import { Auth } from '../core/auth';
import { InrPipe, WhenPipe, newIdempotencyKey } from '../core/format';
import { AdminUser, Page } from '../core/models';
import { Pager, Pill } from '../core/ui';
import { Drawer } from '../core/drawer';

/** User administration: search, enable/disable, change role, unlock, and deposit funds. */
@Component({
  selector: 'app-users',
  imports: [FormsModule, InrPipe, WhenPipe, Pill, Pager, Drawer],
  templateUrl: './users.html',
})
export class UsersPage {
  private api = inject(Api);
  auth = inject(Auth);
  q = '';
  role = '';
  enabled = '';
  page = 0;
  size = 20;
  result = signal<Page<AdminUser> | null>(null);
  loading = signal(true);
  error = signal('');
  message = signal('');
  private timer?: ReturnType<typeof setTimeout>;

  depositFor = signal<AdminUser | null>(null);
  amount: number | null = null;
  note = '';
  busy = signal(false);
  depositError = signal('');
  private depositKey = '';

  constructor() {
    this.load();
  }

  async load() {
    this.loading.set(true);
    this.error.set('');
    try {
      this.result.set(await this.api.users({ q: this.q.trim(), role: this.role, enabled: this.enabled, page: this.page, size: this.size }));
    } catch (e) {
      this.error.set(toApiError(e).message);
    } finally {
      this.loading.set(false);
    }
  }

  filter() {
    this.page = 0;
    this.load();
  }

  search() {
    clearTimeout(this.timer);
    this.timer = setTimeout(() => this.filter(), 300);
  }

  goTo(page: number) {
    this.page = page;
    this.load();
  }

  isSelf(u: AdminUser) {
    return u.id === this.auth.user()?.id;
  }

  async update(u: AdminUser, change: { role?: string; enabled?: boolean; unlock?: boolean }, what: string) {
    if (!confirm(`${what} for ${u.email}?`)) return;
    this.error.set('');
    try {
      await this.api.updateUser(u.id, change);
      this.message.set(`${what}: ${u.email}`);
      await this.load();
    } catch (e) {
      this.error.set(toApiError(e).message);
    }
  }

  openDeposit(u: AdminUser) {
    this.amount = null;
    this.note = '';
    this.depositError.set('');
    this.depositKey = newIdempotencyKey();
    this.depositFor.set(u);
  }

  async deposit() {
    const u = this.depositFor();
    if (!u || this.busy()) return;
    this.busy.set(true);
    this.depositError.set('');
    try {
      const d = await this.api.deposit(this.depositKey, { userId: u.id, amount: Number(this.amount), note: this.note.trim() });
      this.busy.set(false);
      this.depositFor.set(null);
      this.message.set(`${d.reference}: deposited to ${d.accountCode}. New balance ${d.walletBalance.toLocaleString('en-IN', { style: 'currency', currency: 'INR' })}`);
      await this.load();
    } catch (e) {
      const err = toApiError(e);
      this.depositError.set(Object.values(err.fields)[0] ?? err.message);
    } finally {
      this.busy.set(false);
    }
  }
}
