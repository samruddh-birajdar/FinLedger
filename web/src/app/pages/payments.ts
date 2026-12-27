import { Component, OnInit, inject, input, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { Api, Query, downloadUrl, toApiError } from '../core/api';
import { Drawer } from '../core/drawer';
import { InrPipe, WhenPipe, newIdempotencyKey } from '../core/format';
import { Account, Page, Payment, PaymentStatus } from '../core/models';
import { Pager, Pill } from '../core/ui';

/**
 * Payment list with server-side search, status/date/amount filters, sorting and paging.
 * Customers see their own payments and can create new ones; on /admin/payments administrators see everyone's.
 */
@Component({
  selector: 'app-payments',
  imports: [FormsModule, RouterLink, InrPipe, WhenPipe, Pill, Pager, Drawer],
  templateUrl: './payments.html',
})
export class PaymentsPage implements OnInit {
  private api = inject(Api);
  private route = inject(ActivatedRoute);
  private router = inject(Router);
  admin = input(false);

  statuses: PaymentStatus[] = ['PROCESSING', 'SETTLED', 'CANCELLED', 'FAILED'];
  q = '';
  status = '';
  from = '';
  to = '';
  minAmount: number | null = null;
  maxAmount: number | null = null;
  sort = 'createdAt';
  dir: 'asc' | 'desc' = 'desc';
  page = 0;
  size = 20;

  result = signal<Page<Payment> | null>(null);
  loading = signal(true);
  error = signal('');
  message = signal('');
  private searchTimer?: ReturnType<typeof setTimeout>;

  // New-payment drawer
  creating = signal(false);
  busy = signal(false);
  formError = signal('');
  fields = signal<Record<string, string>>({});
  account = signal<Account | null>(null);
  form = { payeeName: '', payeeAccount: '', amount: null as number | null, description: '' };
  /** One key per drawer opening: retrying after a network error re-sends the same key, so it cannot pay twice. */
  private idempotencyKey = '';

  ngOnInit() {
    const qp = this.route.snapshot.queryParamMap;
    this.status = qp.get('status') ?? '';
    this.load();
    if (qp.get('new') && !this.admin()) this.openNew();
  }

  query(): Query {
    return {
      q: this.q.trim(), status: this.status, from: this.from, to: this.to,
      minAmount: this.minAmount, maxAmount: this.maxAmount,
      page: this.page, size: this.size, sort: this.sort, dir: this.dir,
    };
  }

  async load() {
    this.loading.set(true);
    this.error.set('');
    try {
      const q = this.query();
      this.result.set(await (this.admin() ? this.api.allPayments(q) : this.api.payments(q)));
    } catch (e) {
      this.error.set(toApiError(e).message);
    } finally {
      this.loading.set(false);
    }
  }

  filtersChanged() {
    this.page = 0;
    this.load();
  }

  searchChanged() {
    clearTimeout(this.searchTimer);
    this.searchTimer = setTimeout(() => this.filtersChanged(), 300);
  }

  clearFilters() {
    this.q = this.status = this.from = this.to = '';
    this.minAmount = this.maxAmount = null;
    this.filtersChanged();
  }

  goTo(page: number) {
    this.page = page;
    this.load();
  }

  order(field: string) {
    this.dir = this.sort === field && this.dir === 'desc' ? 'asc' : 'desc';
    this.sort = field;
    this.filtersChanged();
  }

  ariaSort(field: string) {
    return this.sort === field ? (this.dir === 'asc' ? 'ascending' : 'descending') : 'none';
  }

  exportUrl() {
    return downloadUrl(this.admin() ? '/api/admin/reports/payments.csv' : '/api/reports/payments.csv', { from: this.from, to: this.to });
  }

  open(p: Payment) {
    this.router.navigate(['/payments', p.id]);
  }

  async openNew() {
    this.form = { payeeName: '', payeeAccount: '', amount: null, description: '' };
    this.formError.set('');
    this.fields.set({});
    this.idempotencyKey = newIdempotencyKey();
    this.creating.set(true);
    try {
      this.account.set(await this.api.myAccount());
    } catch (e) {
      this.formError.set(toApiError(e).message);
    }
  }

  closeNew() {
    this.creating.set(false);
    if (this.route.snapshot.queryParamMap.get('new')) this.router.navigate([], { queryParams: { new: null }, queryParamsHandling: 'merge' });
  }

  async submit() {
    if (this.busy()) return;
    const amount = Number(this.form.amount);
    const balance = this.account()?.balance ?? 0;
    if (!amount || amount <= 0 || Math.round(amount * 100) !== amount * 100) {
      this.fields.set({ amount: 'Enter a positive amount with at most two decimals.' });
      return;
    }
    if (amount > balance) {
      this.fields.set({ amount: 'This is more than your available balance.' });
      return;
    }
    this.busy.set(true);
    this.formError.set('');
    this.fields.set({});
    try {
      const payment = await this.api.createPayment(this.idempotencyKey, {
        payeeName: this.form.payeeName.trim(),
        payeeAccount: this.form.payeeAccount.trim(),
        amount,
        description: this.form.description.trim(),
      });
      this.busy.set(false);
      this.closeNew();
      this.message.set(`${payment.reference} created · ${payment.status.toLowerCase()} · awaiting bank settlement`);
      this.filtersChanged();
    } catch (e) {
      const err = toApiError(e);
      // 422 means the payment was recorded as FAILED; a new attempt needs a new key.
      if (err.status === 422) this.idempotencyKey = newIdempotencyKey();
      this.formError.set(err.status === 422 ? 'Payment failed: insufficient funds. Nothing was debited.' : err.message);
      this.fields.set(err.fields);
    } finally {
      this.busy.set(false);
    }
  }
}
