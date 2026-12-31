import { PaymentTermTypes } from '../models/organization';
import {
  calculateDueDateFromTerm,
  formatPaymentTermSummary,
  resolveEffectivePaymentTerm,
  validatePaymentTermRule,
} from './payment-terms.util';

describe('payment-terms.util', () => {
  it('calculates DAYSAFTERBILLDATE (Example A: Dec 1, 2026 + 14 days = Dec 15, 2026)', () => {
    const due = calculateDueDateFromTerm(new Date(2026, 11, 1), {
      day: 14,
      type: PaymentTermTypes.DAYSAFTERBILLDATE,
    });
    expect(due?.getFullYear()).toBe(2026);
    expect(due?.getMonth()).toBe(11);
    expect(due?.getDate()).toBe(15);
  });

  it('calculates DAYSAFTERBILLMONTH (Example B: Dec 1, 2026 + 20 days after month = Jan 20, 2027)', () => {
    const due = calculateDueDateFromTerm(new Date(2026, 11, 1), {
      day: 20,
      type: PaymentTermTypes.DAYSAFTERBILLMONTH,
    });
    expect(due?.getFullYear()).toBe(2027);
    expect(due?.getMonth()).toBe(0);
    expect(due?.getDate()).toBe(20);
  });

  it('calculates OFFOLLOWINGMONTH (Example C: 20th of following month & clamps shorter months)', () => {
    const due = calculateDueDateFromTerm(new Date(2026, 11, 1), {
      day: 20,
      type: PaymentTermTypes.OFFOLLOWINGMONTH,
    });
    expect(due?.getFullYear()).toBe(2027);
    expect(due?.getMonth()).toBe(0);
    expect(due?.getDate()).toBe(20);

    const febClamped = calculateDueDateFromTerm(new Date(2026, 0, 15), {
      day: 31,
      type: PaymentTermTypes.OFFOLLOWINGMONTH,
    });
    expect(febClamped?.getFullYear()).toBe(2026);
    expect(febClamped?.getMonth()).toBe(1);
    expect(febClamped?.getDate()).toBe(28);
  });

  it('calculates OFCURRENTMONTH and rolls over to next month when day has already passed', () => {
    const sameMonth = calculateDueDateFromTerm(new Date(2026, 11, 1), {
      day: 5,
      type: PaymentTermTypes.OFCURRENTMONTH,
    });
    expect(sameMonth?.getFullYear()).toBe(2026);
    expect(sameMonth?.getMonth()).toBe(11);
    expect(sameMonth?.getDate()).toBe(5);

    const rolledOver = calculateDueDateFromTerm(new Date(2026, 11, 10), {
      day: 5,
      type: PaymentTermTypes.OFCURRENTMONTH,
    });
    expect(rolledOver?.getFullYear()).toBe(2027);
    expect(rolledOver?.getMonth()).toBe(0);
    expect(rolledOver?.getDate()).toBe(5);
  });

  it('prefers Contact override over Organization default per side (Bills vs Sales)', () => {
    const orgTerms = {
      bills: { day: 5, type: PaymentTermTypes.OFCURRENTMONTH },
      sales: { day: 20, type: PaymentTermTypes.OFFOLLOWINGMONTH },
    };
    const contactTerms = {
      bills: null,
      sales: { day: 14, type: PaymentTermTypes.DAYSAFTERBILLDATE },
    };

    const salesRes = resolveEffectivePaymentTerm(orgTerms, contactTerms, false);
    expect(salesRes.source).toBe('CONTACT');
    expect(salesRes.term?.day).toBe(14);

    const billsRes = resolveEffectivePaymentTerm(orgTerms, contactTerms, true);
    expect(billsRes.source).toBe('ORGANIZATION');
    expect(billsRes.term?.day).toBe(5);
  });

  it('validates day bounds per type and formats human-readable summaries', () => {
    expect(validatePaymentTermRule(0, PaymentTermTypes.OFCURRENTMONTH, 'Sales')).toContain('between 1 and 31');
    expect(validatePaymentTermRule(32, PaymentTermTypes.OFFOLLOWINGMONTH, 'Bills')).toContain('between 1 and 31');
    expect(validatePaymentTermRule(14, PaymentTermTypes.DAYSAFTERBILLDATE, 'Sales')).toBeNull();
    expect(formatPaymentTermSummary({ day: 5, type: PaymentTermTypes.OFCURRENTMONTH }, 'bills'))
      .toBe('5th of the current month');
    expect(formatPaymentTermSummary({ day: 20, type: PaymentTermTypes.OFFOLLOWINGMONTH }, 'sales'))
      .toBe('20th of the following month');
  });
});
