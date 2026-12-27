import { Component, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Api, toApiError } from '../core/api';
import { InrPipe, WhenPipe } from '../core/format';
import { AdminStats } from '../core/models';
import { Pill } from '../core/ui';

/** System statistics for administrators, all computed live from the database. */
@Component({
  selector: 'app-admin-overview',
  imports: [RouterLink, InrPipe, WhenPipe, Pill],
  templateUrl: './admin-overview.html',
})
export class AdminOverviewPage {
  private api = inject(Api);
  stats = signal<AdminStats | null>(null);
  loading = signal(true);
  error = signal('');

  constructor() {
    this.load();
  }

  async load() {
    this.loading.set(true);
    this.error.set('');
    try {
      this.stats.set(await this.api.stats());
    } catch (e) {
      this.error.set(toApiError(e).message);
    } finally {
      this.loading.set(false);
    }
  }

  totalPayments(s: AdminStats) {
    return s.paymentsByStatus.reduce((n, t) => n + t.count, 0) || 1;
  }
}
