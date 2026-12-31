import { PaymentTermRule, PaymentTerms, PaymentTermTypes } from '../models/organization';

export interface PaymentTermTypeOption {
  value: PaymentTermTypes;
  label: string;
  shortLabel: string;
  description: string;
  minDay: number;
  maxDay: number;
  dayLabel: string;
  dayPlaceholder: string;
}

export const PAYMENT_TERM_TYPE_OPTIONS: PaymentTermTypeOption[] = [
  {
    value: PaymentTermTypes.DAYSAFTERBILLDATE,
    label: 'Day(s) after the bill/invoice date',
    shortLabel: 'Days after date',
    description: 'Due X days after the bill or invoice issue date.',
    minDay: 0,
    maxDay: 365,
    dayLabel: 'Days',
    dayPlaceholder: 'e.g. 14',
  },
  {
    value: PaymentTermTypes.DAYSAFTERBILLMONTH,
    label: 'Day(s) after the end of the bill/invoice month',
    shortLabel: 'Days after month end',
    description: 'Due X days after the last day of the bill or invoice month.',
    minDay: 0,
    maxDay: 365,
    dayLabel: 'Days',
    dayPlaceholder: 'e.g. 20',
  },
  {
    value: PaymentTermTypes.OFCURRENTMONTH,
    label: 'Of the current month',
    shortLabel: 'Of current month',
    description: 'Due on a specific day of the current month (rolls to next month if already passed).',
    minDay: 1,
    maxDay: 31,
    dayLabel: 'Day of Month',
    dayPlaceholder: 'e.g. 5',
  },
  {
    value: PaymentTermTypes.OFFOLLOWINGMONTH,
    label: 'Of the following month',
    shortLabel: 'Of following month',
    description: 'Due on a specific day of the following month.',
    minDay: 1,
    maxDay: 31,
    dayLabel: 'Day of Month',
    dayPlaceholder: 'e.g. 20',
  },
];

export function getPaymentTermTypeOption(type?: PaymentTermTypes | string | null): PaymentTermTypeOption | undefined {
  if (!type) return undefined;
  return PAYMENT_TERM_TYPE_OPTIONS.find((opt) => opt.value === type);
}

export function getDayBoundsForType(type?: PaymentTermTypes | string | null): { min: number; max: number } {
  const opt = getPaymentTermTypeOption(type);
  if (!opt) {
    return { min: 0, max: 365 };
  }
  return { min: opt.minDay, max: opt.maxDay };
}

export function isTermConfigured(term?: PaymentTermRule | null): term is PaymentTermRule {
  return !!term && term.type != null && term.day != null && !Number.isNaN(Number(term.day));
}

export function validatePaymentTermRule(
  day: number | null | undefined,
  type: PaymentTermTypes | null | undefined,
  label: string
): string | null {
  const hasDay = day !== null && day !== undefined && String(day).trim() !== '';
  const hasType = type !== null && type !== undefined && String(type).trim() !== '';
  if (!hasDay && !hasType) {
    return null; // Unset / optional
  }
  if (!hasType) {
    return `${label} payment term type is required when day is specified.`;
  }
  if (!hasDay) {
    return `${label} payment term day is required when type is selected.`;
  }
  const numericDay = Number(day);
  if (!Number.isInteger(numericDay)) {
    return `${label} day must be a whole number.`;
  }
  const { min, max } = getDayBoundsForType(type);
  if (numericDay < min || numericDay > max) {
    return `${label} day must be between ${min} and ${max} for the selected rule.`;
  }
  return null;
}

function daysInMonth(year: number, monthIndex: number): number {
  return new Date(year, monthIndex + 1, 0).getDate();
}

/**
 * Mirrors backend org.merra.utilities.PaymentTermsCalculator#calculateDueDate.
 */
export function calculateDueDateFromTerm(
  issueDate: Date | string | null | undefined,
  term: PaymentTermRule | null | undefined
): Date | null {
  if (!issueDate || !isTermConfigured(term)) {
    return null;
  }

  const base = issueDate instanceof Date ? new Date(issueDate.getTime()) : new Date(issueDate);
  if (Number.isNaN(base.getTime())) {
    return null;
  }
  base.setHours(0, 0, 0, 0);

  const day = Math.trunc(Number(term.day));
  const year = base.getFullYear();
  const month = base.getMonth();

  switch (term.type) {
    case PaymentTermTypes.DAYSAFTERBILLDATE: {
      const result = new Date(year, month, base.getDate() + day);
      result.setHours(0, 0, 0, 0);
      return result;
    }
    case PaymentTermTypes.DAYSAFTERBILLMONTH: {
      const endOfMonth = new Date(year, month + 1, 0);
      const result = new Date(endOfMonth.getFullYear(), endOfMonth.getMonth(), endOfMonth.getDate() + day);
      result.setHours(0, 0, 0, 0);
      return result;
    }
    case PaymentTermTypes.OFCURRENTMONTH: {
      const clampedCurrent = Math.min(Math.max(day, 1), daysInMonth(year, month));
      const candidate = new Date(year, month, clampedCurrent);
      candidate.setHours(0, 0, 0, 0);
      if (candidate.getTime() < base.getTime()) {
        const nextMonthDate = new Date(year, month + 1, 1);
        const clampedNext = Math.min(
          Math.max(day, 1),
          daysInMonth(nextMonthDate.getFullYear(), nextMonthDate.getMonth())
        );
        const rolled = new Date(nextMonthDate.getFullYear(), nextMonthDate.getMonth(), clampedNext);
        rolled.setHours(0, 0, 0, 0);
        return rolled;
      }
      return candidate;
    }
    case PaymentTermTypes.OFFOLLOWINGMONTH: {
      const nextMonthDate = new Date(year, month + 1, 1);
      const clampedNext = Math.min(
        Math.max(day, 1),
        daysInMonth(nextMonthDate.getFullYear(), nextMonthDate.getMonth())
      );
      const result = new Date(nextMonthDate.getFullYear(), nextMonthDate.getMonth(), clampedNext);
      result.setHours(0, 0, 0, 0);
      return result;
    }
    default:
      return null;
  }
}

export interface EffectivePaymentTermResolution {
  term: PaymentTermRule | null;
  source: 'CONTACT' | 'ORGANIZATION' | 'NONE';
}

export function resolveEffectivePaymentTerm(
  orgTerms: PaymentTerms | null | undefined,
  contactTerms: PaymentTerms | null | undefined,
  isSupplierInvoice: boolean
): EffectivePaymentTermResolution {
  const contactTerm = isSupplierInvoice ? contactTerms?.bills : contactTerms?.sales;
  if (isTermConfigured(contactTerm)) {
    return { term: contactTerm, source: 'CONTACT' };
  }
  const orgTerm = isSupplierInvoice ? orgTerms?.bills : orgTerms?.sales;
  if (isTermConfigured(orgTerm)) {
    return { term: orgTerm, source: 'ORGANIZATION' };
  }
  return { term: null, source: 'NONE' };
}

export function formatOrdinal(n: number): string {
  const abs = Math.abs(Math.trunc(n));
  const mod100 = abs % 100;
  if (mod100 >= 11 && mod100 <= 13) {
    return `${abs}th`;
  }
  switch (abs % 10) {
    case 1:
      return `${abs}st`;
    case 2:
      return `${abs}nd`;
    case 3:
      return `${abs}rd`;
    default:
      return `${abs}th`;
  }
}

export function formatPaymentTermSummary(
  term: PaymentTermRule | null | undefined,
  kind: 'bills' | 'sales' = 'sales'
): string {
  if (!isTermConfigured(term)) {
    return 'Not configured';
  }
  const day = Math.trunc(Number(term.day));
  const docLabel = kind === 'bills' ? 'bill' : 'invoice';

  switch (term.type) {
    case PaymentTermTypes.DAYSAFTERBILLDATE:
      if (day === 0) {
        return `Due on ${docLabel} date (0 days)`;
      }
      return `${day} day${day === 1 ? '' : 's'} after ${docLabel} date`;
    case PaymentTermTypes.DAYSAFTERBILLMONTH:
      if (day === 0) {
        return `End of ${docLabel} month`;
      }
      return `${day} day${day === 1 ? '' : 's'} after end of ${docLabel} month`;
    case PaymentTermTypes.OFCURRENTMONTH:
      return `${formatOrdinal(day)} of the current month`;
    case PaymentTermTypes.OFFOLLOWINGMONTH:
      return `${formatOrdinal(day)} of the following month`;
    default:
      return 'Not configured';
  }
}

export function formatPreviewDate(date: Date | null): string {
  if (!date || Number.isNaN(date.getTime())) {
    return '—';
  }
  return date.toLocaleDateString('en-US', {
    month: 'short',
    day: 'numeric',
    year: 'numeric',
  });
}
