import { Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Api, downloadUrl, toApiError } from '../core/api';
import { Auth } from '../core/auth';
import { InrPipe, LabelPipe, WhenPipe, today } from '../core/format';
import { BalanceReport, PaymentReport, ReconciliationReport } from '../core/models';
import { Pill } from '../core/ui';

/** Date-filtered reports with CSV export. Customers see their own payments; administrators see everything. */
@Component({
  selector: 'app-reports',
  imports: [FormsModule, InrPipe, LabelPipe, WhenPipe, Pill],
  templateUrl: './reports.html',
})
export class ReportsPage {
  private api = inject(Api);
  auth = inject(Auth);
  from = today().slice(0, 8) + '01';
  to = today();
  payments = signal<PaymentReport | null>(null);
  balances = signal<BalanceReport | null>(null);
  reconciliation = signal<ReconciliationReport | null>(null);
  loading = signal(true);
  error = signal('');

  constructor() {
    this.load();
  }

  async load() {
    this.loading.set(true);
    this.error.set('');
    const q = { from: this.from, to: this.to };
    try {
      if (this.auth.isAdmin()) {
        const [p, b, r] = await Promise.all([this.api.allPaymentReport(q), this.api.balanceReport(q), this.api.reconciliationReport(q)]);
        this.payments.set(p);
        this.balances.set(b);
        this.reconciliation.set(r);
      } else {
        this.payments.set(await this.api.myPaymentReport(q));
      }
    } catch (e) {
      this.error.set(toApiError(e).message);
    } finally {
      this.loading.set(false);
    }
  }

  csv(path: string) {
    return downloadUrl(path, { from: this.from, to: this.to });
  }

  maxDaily() {
    return Math.max(1, ...(this.payments()?.daily ?? []).map((d) => d.amount));
  }

  share(amount: number) {
    const total = this.payments()?.totalAmount || 1;
    return (amount * 100) / total;
  }
}
