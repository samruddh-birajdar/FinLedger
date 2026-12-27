import { Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Api, downloadUrl, toApiError } from '../core/api';
import { InrPipe, LabelPipe, WhenPipe } from '../core/format';
import { Account, Page, StatementLine } from '../core/models';
import { Pager } from '../core/ui';

/** The customer's wallet statement: every debit and credit with the running balance. */
@Component({
  selector: 'app-ledger',
  imports: [FormsModule, InrPipe, WhenPipe, LabelPipe, Pager],
  templateUrl: './ledger.html',
})
export class LedgerPage {
  private api = inject(Api);
  account = signal<Account | null>(null);
  lines = signal<Page<StatementLine> | null>(null);
  loading = signal(true);
  error = signal('');
  from = '';
  to = '';
  page = 0;
  size = 20;

  constructor() {
    this.load();
  }

  async load() {
    this.loading.set(true);
    this.error.set('');
    try {
      const [account, lines] = await Promise.all([
        this.api.myAccount(),
        this.api.myStatement({ from: this.from, to: this.to, page: this.page, size: this.size }),
      ]);
      this.account.set(account);
      this.lines.set(lines);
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

  goTo(page: number) {
    this.page = page;
    this.load();
  }

  csvUrl() {
    return downloadUrl('/api/reports/statement.csv', { from: this.from, to: this.to });
  }
}
