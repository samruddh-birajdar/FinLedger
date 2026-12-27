import { Component, OnInit, inject, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Api, toApiError } from '../core/api';
import { Auth } from '../core/auth';
import { InrPipe, LabelPipe, WhenPipe } from '../core/format';
import { PaymentDetail } from '../core/models';
import { Pill } from '../core/ui';

/** One payment with its double-entry postings and reconciliation history. */
@Component({
  selector: 'app-payment-detail',
  imports: [RouterLink, InrPipe, WhenPipe, LabelPipe, Pill],
  templateUrl: './payment-detail.html',
})
export class PaymentDetailPage implements OnInit {
  private api = inject(Api);
  auth = inject(Auth);
  id = input.required<string>();

  detail = signal<PaymentDetail | null>(null);
  loading = signal(true);
  error = signal('');
  message = signal('');
  busy = signal(false);

  ngOnInit() {
    this.load();
  }

  async load() {
    this.loading.set(true);
    this.error.set('');
    try {
      this.detail.set(await this.api.payment(Number(this.id())));
    } catch (e) {
      this.error.set(toApiError(e).message);
    } finally {
      this.loading.set(false);
    }
  }

  async cancel() {
    const p = this.detail()?.payment;
    if (!p || this.busy() || !confirm(`Cancel ${p.reference}? The amount is returned to the wallet.`)) return;
    this.busy.set(true);
    this.error.set('');
    try {
      await this.api.cancelPayment(p.id);
      this.message.set(`${p.reference} cancelled. A reversal entry returned the funds to the wallet.`);
      await this.load();
    } catch (e) {
      this.error.set(toApiError(e).message);
    } finally {
      this.busy.set(false);
    }
  }
}
