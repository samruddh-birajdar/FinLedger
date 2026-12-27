import { HttpClient, HttpErrorResponse, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import {
  Account, AdminStats, AdminUser, ApiError, BalanceReport, Deposit, Integrity, JournalEntry, Page, Payment,
  PaymentDetail, PaymentReport, ReconciliationReport, Run, RunRecord, StatementLine, User, UserDashboard,
} from './models';

/** Query values; empty strings, null and undefined are left out of the URL. */
export type Query = Record<string, string | number | boolean | null | undefined>;

export function params(query: Query = {}): HttpParams {
  let p = new HttpParams();
  for (const [key, value] of Object.entries(query)) {
    if (value !== null && value !== undefined && value !== '') p = p.set(key, String(value));
  }
  return p;
}

/** Builds a same-origin download link (the session cookie authenticates the GET). */
export function downloadUrl(path: string, query: Query = {}): string {
  const q = params(query).toString();
  return path + (q ? '?' + q : '');
}

/** Turns any HTTP failure into the API's error shape, so pages can show `message` and `fields`. */
export function toApiError(error: unknown): ApiError {
  if (error instanceof HttpErrorResponse) {
    const body = error.error;
    if (body && typeof body === 'object' && 'message' in body) {
      return { fields: {}, details: {}, ...body } as ApiError;
    }
    const message =
      error.status === 0
        ? 'Cannot reach the server. Check your connection and try again.'
        : `Request failed (${error.status}).`;
    return { status: error.status, code: 'HTTP_' + error.status, message, fields: {}, details: {} };
  }
  return { status: 0, code: 'CLIENT', message: 'Something went wrong.', fields: {}, details: {} };
}

/** One method per backend endpoint. Every method returns a Promise. */
@Injectable({ providedIn: 'root' })
export class Api {
  private http = inject(HttpClient);

  private get<T>(url: string, query?: Query) {
    return firstValueFrom(this.http.get<T>(url, { params: params(query) }));
  }
  private post<T>(url: string, body: unknown, headers: Record<string, string> = {}) {
    return firstValueFrom(this.http.post<T>(url, body, { headers }));
  }

  // Authentication and profile
  csrf() { return this.get<{ headerName: string }>('/api/auth/csrf'); }
  me() { return this.get<User>('/api/auth/me'); }
  login(email: string, password: string) { return this.post<User>('/api/auth/login', { email, password }); }
  register(body: { email: string; fullName: string; password: string }) { return this.post<User>('/api/auth/register', body); }
  logout() { return this.post<void>('/api/auth/logout', {}); }
  updateProfile(fullName: string) { return firstValueFrom(this.http.put<User>('/api/profile', { fullName })); }
  changePassword(currentPassword: string, newPassword: string) {
    return this.post<void>('/api/profile/password', { currentPassword, newPassword });
  }

  // Customer
  dashboard() { return this.get<UserDashboard>('/api/dashboard'); }
  myAccount() { return this.get<Account>('/api/ledger/account'); }
  myStatement(q: Query) { return this.get<Page<StatementLine>>('/api/ledger/statement', q); }
  payments(q: Query) { return this.get<Page<Payment>>('/api/payments', q); }
  payment(id: number) { return this.get<PaymentDetail>(`/api/payments/${id}`); }
  createPayment(key: string, body: { payeeName: string; payeeAccount: string; amount: number; description: string }) {
    return this.post<Payment>('/api/payments', body, { 'Idempotency-Key': key });
  }
  cancelPayment(id: number) { return this.post<Payment>(`/api/payments/${id}/cancel`, {}); }
  myPaymentReport(q: Query) { return this.get<PaymentReport>('/api/reports/payments', q); }

  // Administration
  stats() { return this.get<AdminStats>('/api/admin/stats'); }
  users(q: Query) { return this.get<Page<AdminUser>>('/api/admin/users', q); }
  updateUser(id: number, body: { role?: string; enabled?: boolean; unlock?: boolean }) {
    return firstValueFrom(this.http.patch<AdminUser>(`/api/admin/users/${id}`, body));
  }
  deposit(key: string, body: { userId: number; amount: number; note: string }) {
    return this.post<Deposit>('/api/admin/deposits', body, { 'Idempotency-Key': key });
  }
  allPayments(q: Query) { return this.get<Page<Payment>>('/api/admin/payments', q); }
  accounts() { return this.get<Account[]>('/api/admin/ledger/accounts'); }
  journal(q: Query) { return this.get<Page<JournalEntry>>('/api/admin/ledger/entries', q); }
  integrity() { return this.get<Integrity>('/api/admin/ledger/integrity'); }
  uploadSettlement(file: File, reprocess: boolean) {
    const form = new FormData();
    form.append('file', file);
    return this.post<Run>(`/api/admin/reconciliation/runs?reprocess=${reprocess}`, form);
  }
  runs(q: Query) { return this.get<Page<Run>>('/api/admin/reconciliation/runs', q); }
  run(id: number) { return this.get<Run>(`/api/admin/reconciliation/runs/${id}`); }
  records(q: Query) { return this.get<Page<RunRecord>>('/api/admin/reconciliation/records', q); }
  resolveRecord(id: number, note: string) { return this.post<RunRecord>(`/api/admin/reconciliation/records/${id}/resolve`, { note }); }
  allPaymentReport(q: Query) { return this.get<PaymentReport>('/api/admin/reports/payments', q); }
  balanceReport(q: Query) { return this.get<BalanceReport>('/api/admin/reports/balances', q); }
  reconciliationReport(q: Query) { return this.get<ReconciliationReport>('/api/admin/reports/reconciliation', q); }
}
