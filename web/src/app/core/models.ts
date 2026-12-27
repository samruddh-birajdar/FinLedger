// TypeScript shapes of the JSON returned by the Spring Boot API (see the *Dtos.java classes).
// Money arrives as a JSON number with two decimals (BigDecimal on the server).

export type Role = 'USER' | 'ADMIN';
export type PaymentStatus = 'PROCESSING' | 'SETTLED' | 'CANCELLED' | 'FAILED';
export type EntryType = 'DEPOSIT' | 'PAYMENT' | 'PAYMENT_REVERSAL' | 'SETTLEMENT';
export type Direction = 'DEBIT' | 'CREDIT';
export type Outcome =
  | 'MATCHED'
  | 'ALREADY_SETTLED'
  | 'AMOUNT_MISMATCH'
  | 'NOT_FOUND'
  | 'DUPLICATE_IN_FILE'
  | 'INVALID_ROW'
  | 'INVALID_STATE'
  | 'MISSING_IN_FILE';
export type ReviewStatus = 'NOT_REQUIRED' | 'OPEN' | 'RESOLVED';

export interface Page<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface ApiError {
  status: number;
  code: string;
  message: string;
  fields: Record<string, string>;
  details: Record<string, unknown>;
}

export interface User {
  id: number;
  email: string;
  fullName: string;
  role: Role;
  createdAt: string;
}

export interface AdminUser extends User {
  enabled: boolean;
  locked: boolean;
  walletCode: string | null;
  walletBalance: number | null;
}

export interface Account {
  id: number;
  code: string;
  name: string;
  type: 'ASSET' | 'LIABILITY';
  ownerId: number | null;
  balance: number;
  currency: string;
}

export interface StatementLine {
  lineId: number;
  entryId: number;
  createdAt: string;
  entryType: EntryType;
  reference: string;
  description: string;
  direction: Direction;
  amount: number;
  balanceAfter: number;
}

export interface JournalLine {
  accountCode: string;
  accountName: string;
  direction: Direction;
  amount: number;
  balanceAfter: number;
}

export interface JournalEntry {
  id: number;
  entryType: EntryType;
  reference: string;
  description: string;
  createdAt: string;
  lines: JournalLine[];
}

export interface Integrity {
  consistent: boolean;
  totalDebits: number;
  totalCredits: number;
  totalAssets: number;
  totalLiabilities: number;
  unbalancedEntries: number[];
  accountMismatches: { accountCode: string; storedBalance: number; ledgerBalance: number }[];
  checkedAt: string;
}

export interface Payment {
  id: number;
  reference: string;
  userId: number;
  payeeName: string;
  payeeAccount: string;
  amount: number;
  currency: string;
  description: string | null;
  status: PaymentStatus;
  failureReason: string | null;
  settledAmount: number | null;
  settledAt: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface PaymentDetail {
  payment: Payment;
  ownerEmail: string | null;
  ledgerEntries: JournalEntry[];
  reconciliation: {
    runId: number;
    outcome: Outcome;
    reportedAmount: number | null;
    message: string;
    reviewStatus: ReviewStatus;
    createdAt: string;
  }[];
}

export interface Deposit {
  id: number;
  reference: string;
  accountCode: string;
  amount: number;
  note: string | null;
  createdAt: string;
  walletBalance: number;
}

export interface Run {
  id: number;
  fileName: string;
  reprocessOf: number | null;
  uploadedBy: number;
  totalRows: number;
  matched: number;
  alreadySettled: number;
  mismatched: number;
  notFound: number;
  duplicates: number;
  invalid: number;
  invalidState: number;
  missingInFile: number;
  createdAt: string;
}

export interface RunRecord {
  id: number;
  runId: number;
  lineNumber: number | null;
  reference: string | null;
  reportedAmount: number | null;
  expectedAmount: number | null;
  paymentId: number | null;
  outcome: Outcome;
  message: string;
  reviewStatus: ReviewStatus;
  reviewNote: string | null;
  reviewedAt: string | null;
}

export interface StatusTotal {
  status: PaymentStatus;
  count: number;
  amount: number;
}

export interface UserDashboard {
  account: Account;
  byStatus: StatusTotal[];
  paidThisMonth: number;
  recent: Payment[];
}

export interface AdminStats {
  users: number;
  enabledUsers: number;
  admins: number;
  paymentsByStatus: StatusTotal[];
  paymentsToday: number;
  volumeToday: number;
  bankBalance: number;
  clearingBalance: number;
  walletBalances: number;
  openExceptions: number;
  lastRun: Run | null;
  ledgerConsistent: boolean;
  generatedAt: string;
}

export interface PaymentReport {
  from: string | null;
  to: string | null;
  totalCount: number;
  totalAmount: number;
  byStatus: StatusTotal[];
  daily: { date: string; count: number; amount: number }[];
}

export interface BalanceReport {
  from: string | null;
  to: string | null;
  accounts: {
    code: string;
    name: string;
    type: string;
    openingBalance: number;
    debits: number;
    credits: number;
    closingBalance: number;
  }[];
}

export interface ReconciliationReport {
  from: string | null;
  to: string | null;
  runs: number;
  outcomes: { outcome: Outcome; count: number }[];
  openExceptions: number;
  runList: Run[];
}
