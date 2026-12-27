import { Component, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Api, toApiError } from '../core/api';
import { Auth } from '../core/auth';
import { InrPipe, WhenPipe } from '../core/format';
import { PaymentStatus, UserDashboard } from '../core/models';
import { Pill } from '../core/ui';

@Component({
  selector: 'app-dashboard',
  imports: [RouterLink, InrPipe, WhenPipe, Pill],
  templateUrl: './dashboard.html',
})
export class DashboardPage {
  private api = inject(Api);
  auth = inject(Auth);
  data = signal<UserDashboard | null>(null);
  loading = signal(true);
  error = signal('');
  icons: Record<PaymentStatus, string> = {
    PROCESSING: 'clock-3', SETTLED: 'circle-check', CANCELLED: 'undo-2', FAILED: 'circle-alert',
  };

  constructor() {
    this.load();
  }

  async load() {
    this.loading.set(true);
    this.error.set('');
    try {
      this.data.set(await this.api.dashboard());
    } catch (e) {
      this.error.set(toApiError(e).message);
    } finally {
      this.loading.set(false);
    }
  }
}
