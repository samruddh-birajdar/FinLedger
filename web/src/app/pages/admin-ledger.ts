import { Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Api, toApiError } from '../core/api';
import { InrPipe, LabelPipe, WhenPipe } from '../core/format';
import { Account, EntryType, Integrity, JournalEntry, Page } from '../core/models';
import { Pager } from '../core/ui';

/** Chart of accounts, the integrity check and the full journal. */
@Component({
  selector: 'app-admin-ledger',
  imports: [FormsModule, InrPipe, LabelPipe, WhenPipe, Pager],
  templateUrl: './admin-ledger.html',
})
export class AdminLedgerPage {
  private api = inject(Api);
  types: EntryType[] = ['DEPOSIT', 'PAYMENT', 'PAYMENT_REVERSAL', 'SETTLEMENT'];
  accounts = signal<Account[]>([]);
  integrity = signal<Integrity | null>(null);
  journal = signal<Page<JournalEntry> | null>(null);
  loading = signal(true);
  error = signal('');
  type = '';
  from = '';
  to = '';
  page = 0;
  size = 15;

  constructor() {
    this.load();
  }

  async load() {
    this.loading.set(true);
    this.error.set('');
    try {
      const [accounts, integrity, journal] = await Promise.all([
        this.api.accounts(),
        this.api.integrity(),
        this.api.journal({ type: this.type, from: this.from, to: this.to, page: this.page, size: this.size }),
      ]);
      this.accounts.set(accounts);
      this.integrity.set(integrity);
      this.journal.set(journal);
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

  system() {
    return this.accounts().filter((a) => a.ownerId === null);
  }

  wallets() {
    return this.accounts().filter((a) => a.ownerId !== null);
  }
}
