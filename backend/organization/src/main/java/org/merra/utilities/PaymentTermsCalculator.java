package org.merra.utilities;

import java.time.LocalDate;
import java.time.YearMonth;

import org.merra.dto.PaymentTermsDto;
import org.merra.entities.Contact;
import org.merra.entities.Organization;
import org.merra.entities.embedded.PaymentTermsEmb;
import org.merra.enums.PaymentTermTypes;

/**
 * Validates payment term rules, resolves effective payment terms (Contact override
 * taking precedence over Organization defaults), and calculates invoice/bill due dates.
 */
public final class PaymentTermsCalculator {

    private static final int MAX_DAYS_OFFSET = 365;
    private static final int MIN_DAY_OF_MONTH = 1;
    private static final int MAX_DAY_OF_MONTH = 31;

    private PaymentTermsCalculator() {
    }

    /**
     * Validates and normalizes a {@link PaymentTermsDto} into a {@link PaymentTermsEmb}.
     * Empty terms (both day and type null) normalize to {@code null}.
     *
     * @param dto   the incoming payment terms payload (may be null)
     * @param allowEmptyWrapper when {@code true}, returns an empty {@link PaymentTermsEmb}
     *                          instead of {@code null} (suitable for {@link Organization}
     *                          where the column is non-null)
     * @return validated {@link PaymentTermsEmb}, or {@code null} when {@code allowEmptyWrapper} is false and empty
     */
    public static PaymentTermsEmb validateAndNormalize(PaymentTermsDto dto, boolean allowEmptyWrapper) {
        if (dto == null || dto.isEmpty()) {
            return allowEmptyWrapper ? new PaymentTermsEmb() : null;
        }
        PaymentTermsEmb.Term bills = validateAndNormalizeTerm(dto.bills(), "Bills");
        PaymentTermsEmb.Term sales = validateAndNormalizeTerm(dto.sales(), "Sales");
        if (bills == null && sales == null) {
            return allowEmptyWrapper ? new PaymentTermsEmb() : null;
        }
        return new PaymentTermsEmb(bills, sales);
    }

    /**
     * Validates and normalizes a single payment term rule.
     */
    public static PaymentTermsEmb.Term validateAndNormalizeTerm(PaymentTermsDto.TermDto term, String label) {
        if (term == null || term.isEmpty()) {
            return null;
        }
        PaymentTermTypes type = term.type();
        Integer day = term.day();
        if (type == null) {
            throw new IllegalArgumentException(label + " payment term type is required when day is specified.");
        }
        if (day == null) {
            throw new IllegalArgumentException(label + " payment term day is required when type is specified.");
        }
        validateDayForType(day, type, label);
        return new PaymentTermsEmb.Term(day, type);
    }

    public static void validateDayForType(int day, PaymentTermTypes type, String label) {
        switch (type) {
            case DAYSAFTERBILLDATE, DAYSAFTERBILLMONTH -> {
                if (day < 0 || day > MAX_DAYS_OFFSET) {
                    throw new IllegalArgumentException(
                            label + " payment term day must be between 0 and " + MAX_DAYS_OFFSET
                                    + " for " + type.name() + ".");
                }
            }
            case OFCURRENTMONTH, OFFOLLOWINGMONTH -> {
                if (day < MIN_DAY_OF_MONTH || day > MAX_DAY_OF_MONTH) {
                    throw new IllegalArgumentException(
                            label + " payment term day must be between " + MIN_DAY_OF_MONTH
                                    + " and " + MAX_DAY_OF_MONTH + " for " + type.name() + ".");
                }
            }
        }
    }

    /**
     * Resolves the effective payment term for an invoice or bill.
     * Contact-level payment terms take precedence over organization-wide defaults.
     *
     * @param organization      the issuing/owning organization
     * @param contact           the invoice contact (customer or supplier)
     * @param isSupplierInvoice {@code true} for supplier bills (AP / Bills),
     *                          {@code false} for customer sales invoices (AR / Sales)
     * @return the effective {@link PaymentTermsEmb.Term}, or {@code null} if unset on both levels
     */
    public static PaymentTermsEmb.Term resolveEffectiveTerm(
            Organization organization,
            Contact contact,
            boolean isSupplierInvoice) {
        PaymentTermsEmb.Term contactTerm = extractTerm(contact != null ? contact.getPaymentTerms() : null, isSupplierInvoice);
        if (isValidTerm(contactTerm)) {
            return contactTerm;
        }
        PaymentTermsEmb.Term orgTerm = extractTerm(organization != null ? organization.getPaymentTerms() : null, isSupplierInvoice);
        if (isValidTerm(orgTerm)) {
            return orgTerm;
        }
        return null;
    }

    private static PaymentTermsEmb.Term extractTerm(PaymentTermsEmb emb, boolean isSupplierInvoice) {
        if (emb == null) {
            return null;
        }
        return isSupplierInvoice ? emb.getBills() : emb.getSales();
    }

    private static boolean isValidTerm(PaymentTermsEmb.Term term) {
        return term != null && term.getDay() != null && term.getType() != null;
    }

    /**
     * Calculates the default due date from an invoice/bill issue date and payment term rule.
     *
     * <ul>
     *   <li>{@code DAYSAFTERBILLDATE}: {@code issueDate + day}</li>
     *   <li>{@code DAYSAFTERBILLMONTH}: {@code endOfMonth(issueDate) + day}</li>
     *   <li>{@code OFCURRENTMONTH}: specified day of the invoice month (clamped to month-end);
     *       if that date is earlier than {@code issueDate}, rolls over to the same day of the
     *       following month (clamped to month-end)</li>
     *   <li>{@code OFFOLLOWINGMONTH}: specified day of the following month (clamped to month-end)</li>
     * </ul>
     */
    public static LocalDate calculateDueDate(LocalDate issueDate, PaymentTermsEmb.Term term) {
        if (issueDate == null || !isValidTerm(term)) {
            return null;
        }
        int day = term.getDay();
        PaymentTermTypes type = term.getType();
        validateDayForType(day, type, "Payment");

        return switch (type) {
            case DAYSAFTERBILLDATE -> issueDate.plusDays(day);
            case DAYSAFTERBILLMONTH -> issueDate.withDayOfMonth(issueDate.lengthOfMonth()).plusDays(day);
            case OFCURRENTMONTH -> {
                LocalDate currentMonthCandidate = issueDate.withDayOfMonth(Math.min(day, issueDate.lengthOfMonth()));
                if (currentMonthCandidate.isBefore(issueDate)) {
                    YearMonth nextMonth = YearMonth.from(issueDate).plusMonths(1);
                    yield nextMonth.atDay(Math.min(day, nextMonth.lengthOfMonth()));
                }
                yield currentMonthCandidate;
            }
            case OFFOLLOWINGMONTH -> {
                YearMonth nextMonth = YearMonth.from(issueDate).plusMonths(1);
                yield nextMonth.atDay(Math.min(day, nextMonth.lengthOfMonth()));
            }
        };
    }

    /**
     * Resolves the effective payment term for the given organization/contact/invoice type
     * and computes the default due date, or returns {@code null} if no terms are configured.
     */
    public static LocalDate resolveDefaultDueDate(
            Organization organization,
            Contact contact,
            boolean isSupplierInvoice,
            LocalDate issueDate) {
        if (issueDate == null) {
            return null;
        }
        PaymentTermsEmb.Term effectiveTerm = resolveEffectiveTerm(organization, contact, isSupplierInvoice);
        return calculateDueDate(issueDate, effectiveTerm);
    }
}
