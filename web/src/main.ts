import 'zone.js';
import { Component, ViewChild, ElementRef, HostListener } from '@angular/core';
import { bootstrapApplication } from '@angular/platform-browser';
import { FormsModule } from '@angular/forms';

import { seed } from './data';

type Row = (typeof seed)[number];
@Component({ selector: 'app-root', imports: [FormsModule], templateUrl: './view.html' })
class App {
  preview =
    location.search === '?demo=local' || location.protocol === 'file:' || (location.hostname === 'localhost' && location.port === '4201');
  connected = this.preview;
  rows: Row[] = this.preview ? JSON.parse(sessionStorage.getItem('rows') || 'null') || seed : seed;
  filter = 'All';
  query = '';
  message = '';
  busy = false;
  current?: Row;
  creating = false;
  title = '';
  note = '';
  amount: number | null = null;
  statuses = ['All', 'Pending', 'Mismatch', 'Matched'];
  tab = 0;
  panel = '';
  loading = !this.preview;
  issue = '';
  page = 0;
  size = 8;
  sortKey = 'id';
  direction = -1;
  lastFocus?: HTMLElement;
  @ViewChild('drawer', { static: true }) drawer!: ElementRef<HTMLDialogElement>;
  @ViewChild('search') search?: ElementRef<HTMLInputElement>;
  @HostListener('document:keydown', ['$event'])
  shortcut(e: KeyboardEvent) {
    if (e.key === '/' && !this.panel && this.search && !(e.target instanceof HTMLInputElement)) {
      e.preventDefault();
      this.search.nativeElement.focus();
    }
  }
  money(value: number) {
    return '₹' + value.toLocaleString('en-IN');
  }
  setTab(idx: number) {
    this.tab = idx;
    this.sortKey = 'id';
    this.direction = -1;
    this.reset();
    this.message = '';
    window.scrollTo(0, 0);
  }
  reset() {
    this.query = '';
    this.filter = 'All';
    this.page = 0;
  }
  choose(status: string) {
    this.filter = this.filter === status ? 'All' : status;
    this.page = 0;
  }
  order(key: string) {
    this.direction = key === this.sortKey ? -this.direction : 1;
    this.sortKey = key;
    this.page = 0;
  }
  subset(s: string) {
    return this.rows.filter((r) => s === 'All' || r.status === s);
  }
  sum(s: string) {
    return this.subset(s).reduce((total, r) => total + r.amount, 0);
  }
  percent(s: string) {
    return Math.round((this.subset(s).length * 100) / (this.rows.length || 1));
  }
  get shown() {
    const q = this.query.toLowerCase().trim();
    const key = this.sortKey as keyof Row;
    return this.subset(this.activeFilter)
      .filter((r) => (r.id + ' ' + r.title).toLowerCase().includes(q))
      .sort(
        (a, b) =>
          this.direction *
          (key === 'amount'
            ? a.amount - b.amount
            : String(a[key]).localeCompare(String(b[key]), 'en', { numeric: true })),
      );
  }
  get visible() {
    return this.shown.slice(this.page * this.size, (this.page + 1) * this.size);
  }
  get end() {
    return Math.min((this.page + 1) * this.size, this.shown.length);
  }
  show(panel: string) {
    this.panel = panel;
    this.message = '';
    this.issue = '';
    if (!this.drawer.nativeElement.open) {
      this.lastFocus = document.activeElement as HTMLElement;
      this.drawer.nativeElement.showModal();
    }
    this.drawer.nativeElement.scrollTop = 0;
    setTimeout(() =>
      this.drawer.nativeElement
        .querySelector<HTMLElement>('input:not([type=file]),textarea,select')
        ?.focus(),
    );
  }
  close() {
    if (this.busy) return;
    this.panel = '';
    this.creating = false;
    this.current = undefined;
    this.drawer.nativeElement.close();
    this.lastFocus?.focus();
  }
  waking = false;
  // Only retry initial workspace reads. Never automatically replay a write.
  private async initialRows() {
    const deadline = Date.now() + 150_000;
    for (;;) {
      try {
        return await this.api();
      } catch (error) {
        if (this.connected || Date.now() >= deadline ||
            (error instanceof Response && error.status < 500 && ![408,429].includes(error.status))) throw error;
        this.waking = true;
        await new Promise(resolve => setTimeout(resolve, 4000));
      }
    }
  }
  async load() {
    const timer = setTimeout(() => this.waking = true, 3500);
    this.loading = true;
    this.issue = '';
    try {
      if (!this.preview) {
        this.rows = await this.initialRows();
        this.connected = true;
      }
      this.page = 0;
    } catch {
      this.issue = 'Could not load payments. Retry when the service is ready.';
    } finally {
      clearTimeout(timer);
      this.waking = false;
      this.loading = false;
    }
  }
  get activeFilter() {
    return this.filter;
  }
  statement?: {
    operating: number;
    settlement: number;
    postings: { reference: string; account: string; delta: number }[];
  };
  constructor() {
    if (this.preview) this.updatePreview();
    else this.load();
  }
  updatePreview() {
    const fresh = this.rows.filter((r) => !seed.some((item) => item.id === r.id));
    const settlement = fresh.reduce((sum, r) => sum + r.amount, 0);
    this.statement = {
      operating: 10000000 - settlement,
      settlement,
      postings: fresh.reverse().flatMap((r) => [
        { reference: r.id, account: 'operating', delta: -r.amount },
        { reference: r.id, account: 'settlement', delta: r.amount },
      ]),
    };
  }
  initials(t: string) {
    return t
      .trim()
      .split(/\s+/)
      .slice(0, 2)
      .map((w) => w[0])
      .join('')
      .toUpperCase();
  }
  settled(r: Row) {
    return r.status === 'Matched' ? r.amount : Number(r.note.match(/INR (\d+)/)?.[1] || 0);
  }
  variance(r: Row) {
    const n = this.settled(r) - r.amount;
    return (n < 0 ? '−' : n > 0 ? '+' : '') + this.money(Math.abs(n));
  }
  async importFile(input: HTMLInputElement) {
    const file = input.files?.[0];
    if (!file || this.busy) return;
    input.value = '';
    if (file.size > 2000) {
      this.issue = 'File exceeds 2,000 bytes.';
      return;
    }
    this.busy = true;
    this.issue = '';
    try {
      const csv = (await file.text()).trim();
      const [header, ...lines] = csv.split(/\r?\n/);
      if (
        header !== 'reference,amount' ||
        !lines.length ||
        lines.some(
          (l) => !/^([A-Z0-9-]{1,30}),[1-9][0-9]{0,7}$/.test(l) || Number(l.split(',')[1]) > 10000000,
        )
      ) {
        this.issue = 'Check the header and use positive whole amounts up to ₹1,00,00,000.';
        return;
      }
      const unknown = lines.find((l) => !this.rows.some((r) => r.id === l.split(',')[0]));
      if (unknown) {
        this.issue = 'Unknown reference ' + unknown.split(',')[0] + '. Check the payment list.';
        return;
      }
      if (this.preview) {
        for (const entry of lines) {
          const [id, value] = entry.split(',');
          const row = this.rows.find((x) => x.id === id)!;
          row.status = row.amount === Number(value) ? 'Matched' : 'Mismatch';
          row.note = 'Reported INR ' + value;
        }
        sessionStorage.setItem('rows', JSON.stringify(this.rows));
      } else {
        const result = await fetch('/api/settlements', {
          method: 'POST',
          headers: { 'Content-Type': 'text/csv' },
          body: csv,
        });
        if (!result.ok) throw Error();
        const run = await result.json();
        await this.load();
        if (this.issue) return;
        if (run.status !== 'COMPLETED') {
          this.issue =
            run.status === 'ALREADY_COMPLETED'
              ? 'This file was already processed.'
              : 'Import stopped. Check your records before retrying.';
          return;
        }
      }
      this.busy = false;
      this.close();
      this.setTab(0);
      this.message = 'Settlement import complete · ' + lines.length + ' rows processed';
    } catch {
      this.issue = 'Import failed. Check the CSV and try again.';
    } finally {
      this.busy = false;
    }
  }
  async api(command?: object): Promise<Row[]> {
    const response = await fetch(
      '/api',
      command
        ? { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(command) }
        : { signal: AbortSignal.timeout(45000) },
    );
    if (!response.ok) throw response;
    const records = await response.json();
    const summary = await fetch('/api/ledger', {signal: AbortSignal.timeout(45000)});
    if (!summary.ok) throw summary;
    this.statement = await summary.json();
    return records;
  }
  open(r?: Row) {
    if (!this.connected || this.loading) return;
    this.show('record');
    this.current = r;
    this.creating = !r;
    this.title = '';
    this.note = '';
    this.amount = null;
    this.message = '';
  }
  async save() {
    if (this.busy || !this.connected) return;
    this.issue = '';
    const r = this.current;
    const amount = this.amount || 0;
    const title = this.title.trim(),
      note = this.note.trim();
    const id = r?.id || 'TX-' + (1 + Math.max(1086, ...this.rows.map((x) => Number(x.id.split('-')[1]))));
    if (amount < 1 || amount > 10000000 || !Number.isInteger(amount)) {
      this.issue = 'Enter a whole amount between ₹1 and ₹1,00,00,000.';
      return;
    }
    if (!r && this.statement && amount > this.statement.operating) {
      this.issue = 'Amount exceeds your operating balance.';
      return;
    }
    const action = r ? 'match' : 'create';
    const next = r
      ? { ...r, status: amount === r.amount ? 'Matched' : 'Mismatch', note: 'Reported INR ' + amount }
      : { id, title, amount, status: 'Pending', note: '' };
    if (this.creating && (!title || this.rows.length >= 200)) {
      this.issue = !title ? 'Enter a counterparty.' : 'This workspace has reached 200 records.';
      return;
    }
    this.busy = true;
    try {
      this.rows = this.preview
        ? r
          ? this.rows.map((x) => (x.id === id ? next : x))
          : [next, ...this.rows]
        : await this.api({ id, title, amount, action, note });
      if (this.preview) sessionStorage.setItem('rows', JSON.stringify(this.rows));
      this.message = id + ' · ' + next.status;
      this.busy = false;
      this.close();
      this.reset();
      if (this.preview) this.updatePreview();
    } catch {
      this.issue = 'Update failed. Refresh and check the record before retrying.';
    } finally {
      this.busy = false;
    }
  }
  export() {
    const content = [
      'Reference,Amount_INR,Status',
      ...this.shown.map((x) => [x.id, x.amount, x.status].join(',')),
    ].join('\n');
    const a = document.createElement('a');
    a.href = URL.createObjectURL(new Blob([content], { type: 'text/csv' }));
    a.download = 'FinLedger.csv';
    a.click();
    URL.revokeObjectURL(a.href);
  }
}
bootstrapApplication(App);
