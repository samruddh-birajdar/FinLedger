import { Component, OnInit, effect, inject, input, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { Api, toApiError } from '../core/api';
import { Drawer } from '../core/drawer';
import { InrPipe, LabelPipe, WhenPipe } from '../core/format';
import { Outcome, Page, Run, RunRecord } from '../core/models';
import { Pager, Pill } from '../core/ui';

export const OUTCOMES: Outcome[] = [
  'MATCHED', 'ALREADY_SETTLED', 'AMOUNT_MISMATCH', 'NOT_FOUND', 'DUPLICATE_IN_FILE', 'INVALID_ROW', 'INVALID_STATE', 'MISSING_IN_FILE',
];

/** Table of reconciliation records with filters and the "resolve" review action. Used on both pages below. */
@Component({
  selector: 'app-records',
  imports: [FormsModule, RouterLink, InrPipe, LabelPipe, Pill, Pager, Drawer],
  templateUrl: './records.html',
})
export class RecordsTable {
  private api = inject(Api);
  runId = input<number | null>(null);
  initialReview = input('');
  outcomes = OUTCOMES;
  outcome = '';
  review = '';
  page = 0;
  size = 25;
  result = signal<Page<RunRecord> | null>(null);
  loading = signal(true);
  error = signal('');

  resolving = signal<RunRecord | null>(null);
  note = '';
  busy = signal(false);
  resolveError = signal('');

  constructor() {
    effect(() => {
      this.review = this.initialReview();
      this.runId();
      this.page = 0;
      this.load();
    });
  }

  async load() {
    this.loading.set(true);
    this.error.set('');
    try {
      this.result.set(await this.api.records({ runId: this.runId(), outcome: this.outcome, review: this.review, page: this.page, size: this.size }));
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

  difference(r: RunRecord) {
    return r.reportedAmount !== null && r.expectedAmount !== null ? r.reportedAmount - r.expectedAmount : null;
  }

  openResolve(r: RunRecord) {
    this.note = '';
    this.resolveError.set('');
    this.resolving.set(r);
  }

  async resolve() {
    const r = this.resolving();
    if (!r || this.busy()) return;
    this.busy.set(true);
    try {
      await this.api.resolveRecord(r.id, this.note.trim());
      this.busy.set(false);
      this.resolving.set(null);
      await this.load();
    } catch (e) {
      const err = toApiError(e);
      this.resolveError.set(err.fields['note'] ?? err.message);
    } finally {
      this.busy.set(false);
    }
  }
}

/** Upload a settlement CSV, list previous runs and review open exceptions. */
@Component({
  selector: 'app-reconciliation',
  imports: [FormsModule, RouterLink, WhenPipe, RecordsTable, Pager],
  templateUrl: './reconciliation.html',
})
export class ReconciliationPage implements OnInit {
  private api = inject(Api);
  private router = inject(Router);
  file = signal<File | null>(null);
  busy = signal(false);
  uploadError = signal('');
  duplicateRun = signal<number | null>(null);
  runs = signal<Page<Run> | null>(null);
  loading = signal(true);
  error = signal('');
  page = 0;

  ngOnInit() {
    this.loadRuns();
  }

  async loadRuns() {
    this.loading.set(true);
    this.error.set('');
    try {
      this.runs.set(await this.api.runs({ page: this.page, size: 10 }));
    } catch (e) {
      this.error.set(toApiError(e).message);
    } finally {
      this.loading.set(false);
    }
  }

  goTo(page: number) {
    this.page = page;
    this.loadRuns();
  }

  choose(input: HTMLInputElement) {
    const f = input.files?.[0] ?? null;
    this.uploadError.set('');
    this.duplicateRun.set(null);
    if (f && !f.name.toLowerCase().endsWith('.csv')) {
      this.uploadError.set('Choose a .csv file.');
      this.file.set(null);
    } else if (f && f.size > 1024 * 1024) {
      this.uploadError.set('The file exceeds the 1 MB limit.');
      this.file.set(null);
    } else {
      this.file.set(f);
    }
  }

  async upload(reprocess = false) {
    const f = this.file();
    if (!f || this.busy()) return;
    this.busy.set(true);
    this.uploadError.set('');
    this.duplicateRun.set(null);
    try {
      const run = await this.api.uploadSettlement(f, reprocess);
      await this.router.navigate(['/reconciliation', run.id]);
    } catch (e) {
      const err = toApiError(e);
      this.uploadError.set(err.message);
      if (err.code === 'DUPLICATE_FILE') this.duplicateRun.set(Number(err.details['runId']));
    } finally {
      this.busy.set(false);
    }
  }

  exceptions(r: Run) {
    return r.mismatched + r.notFound + r.duplicates + r.invalid + r.invalidState + r.missingInFile;
  }
}

/** Result of one run: counters and every record. */
@Component({
  selector: 'app-run',
  imports: [RouterLink, WhenPipe, RecordsTable],
  templateUrl: './run.html',
})
export class RunPage implements OnInit {
  private api = inject(Api);
  id = input.required<string>();
  run = signal<Run | null>(null);
  error = signal('');

  async ngOnInit() {
    try {
      this.run.set(await this.api.run(Number(this.id())));
    } catch (e) {
      this.error.set(toApiError(e).message);
    }
  }

  runId() {
    return Number(this.id());
  }
}
