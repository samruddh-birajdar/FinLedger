import { Pipe, PipeTransform } from '@angular/core';

const inr = new Intl.NumberFormat('en-IN', { style: 'currency', currency: 'INR', minimumFractionDigits: 2 });
const dateTime = new Intl.DateTimeFormat('en-IN', {
  day: '2-digit', month: 'short', year: 'numeric', hour: '2-digit', minute: '2-digit', timeZone: 'Asia/Kolkata',
});

export function money(value: number | null | undefined): string {
  return value === null || value === undefined ? '—' : inr.format(value);
}

/** ₹12,34,567.00 — Indian digit grouping. */
@Pipe({ name: 'inr' })
export class InrPipe implements PipeTransform {
  transform(value: number | null | undefined): string {
    return money(value);
  }
}

/** 27 Dec 2026, 10:42 am in Indian Standard Time. */
@Pipe({ name: 'when' })
export class WhenPipe implements PipeTransform {
  transform(value: string | null | undefined): string {
    return value ? dateTime.format(new Date(value)) : '—';
  }
}

/** UPPER_SNAKE → "Upper snake" for status labels. */
@Pipe({ name: 'label' })
export class LabelPipe implements PipeTransform {
  transform(value: string | null | undefined): string {
    if (!value) return '';
    const text = value.toLowerCase().replace(/_/g, ' ');
    return text.charAt(0).toUpperCase() + text.slice(1);
  }
}

/** Today's date in India as YYYY-MM-DD (for date inputs). */
export function today(): string {
  return new Intl.DateTimeFormat('en-CA', { timeZone: 'Asia/Kolkata' }).format(new Date());
}

export function newIdempotencyKey(): string {
  return crypto.randomUUID();
}
