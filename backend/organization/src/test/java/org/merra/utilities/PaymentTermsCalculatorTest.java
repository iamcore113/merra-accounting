package org.merra.utilities;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.merra.dto.PaymentTermsDto;
import org.merra.entities.Contact;
import org.merra.entities.Organization;
import org.merra.entities.embedded.PaymentTermsEmb;
import org.merra.enums.PaymentTermTypes;

class PaymentTermsCalculatorTest {

    @Test
    @DisplayName("Example A: 14 DAYSAFTERBILLDATE on Dec 1, 2026 -> Dec 15, 2026")
    void daysAfterBillDate_calculatesExpectedDueDate() {
        PaymentTermsEmb.Term term = new PaymentTermsEmb.Term(14, PaymentTermTypes.DAYSAFTERBILLDATE);
        assertThat(PaymentTermsCalculator.calculateDueDate(LocalDate.of(2026, 12, 1), term))
                .isEqualTo(LocalDate.of(2026, 12, 15));
    }

    @Test
    @DisplayName("Example B: 20 DAYSAFTERBILLMONTH on Dec 1, 2026 -> Jan 20, 2027")
    void daysAfterBillMonth_calculatesExpectedDueDate() {
        PaymentTermsEmb.Term term = new PaymentTermsEmb.Term(20, PaymentTermTypes.DAYSAFTERBILLMONTH);
        assertThat(PaymentTermsCalculator.calculateDueDate(LocalDate.of(2026, 12, 1), term))
                .isEqualTo(LocalDate.of(2027, 1, 20));
    }

    @Test
    @DisplayName("Example C: 20 OFFOLLOWINGMONTH on Dec 1, 2026 -> Jan 20, 2027 and clamps to shorter months")
    void ofFollowingMonth_calculatesAndClampsToMonthEnd() {
        PaymentTermsEmb.Term twentieth = new PaymentTermsEmb.Term(20, PaymentTermTypes.OFFOLLOWINGMONTH);
        assertThat(PaymentTermsCalculator.calculateDueDate(LocalDate.of(2026, 12, 1), twentieth))
                .isEqualTo(LocalDate.of(2027, 1, 20));

        PaymentTermsEmb.Term thirtyFirst = new PaymentTermsEmb.Term(31, PaymentTermTypes.OFFOLLOWINGMONTH);
        assertThat(PaymentTermsCalculator.calculateDueDate(LocalDate.of(2026, 1, 15), thirtyFirst))
                .isEqualTo(LocalDate.of(2026, 2, 28));
        assertThat(PaymentTermsCalculator.calculateDueDate(LocalDate.of(2028, 1, 15), thirtyFirst))
                .isEqualTo(LocalDate.of(2028, 2, 29));
    }

    @Test
    @DisplayName("OFCURRENTMONTH uses current month when on/after issue date, rolls over when passed, and clamps")
    void ofCurrentMonth_handlesSameMonthRolloverAndClamping() {
        PaymentTermsEmb.Term fifth = new PaymentTermsEmb.Term(5, PaymentTermTypes.OFCURRENTMONTH);

        // Dec 1 -> Dec 5
        assertThat(PaymentTermsCalculator.calculateDueDate(LocalDate.of(2026, 12, 1), fifth))
                .isEqualTo(LocalDate.of(2026, 12, 5));

        // Dec 5 (same day) -> Dec 5
        assertThat(PaymentTermsCalculator.calculateDueDate(LocalDate.of(2026, 12, 5), fifth))
                .isEqualTo(LocalDate.of(2026, 12, 5));

        // Dec 10 (past 5th) -> rolls over to Jan 5, 2027
        assertThat(PaymentTermsCalculator.calculateDueDate(LocalDate.of(2026, 12, 10), fifth))
                .isEqualTo(LocalDate.of(2027, 1, 5));

        // Feb 10, 2026 with day 31 -> clamps to Feb 28, 2026
        PaymentTermsEmb.Term thirtyFirst = new PaymentTermsEmb.Term(31, PaymentTermTypes.OFCURRENTMONTH);
        assertThat(PaymentTermsCalculator.calculateDueDate(LocalDate.of(2026, 2, 10), thirtyFirst))
                .isEqualTo(LocalDate.of(2026, 2, 28));
    }

    @Test
    @DisplayName("resolveEffectiveTerm prefers Contact override over Organization default per side (Bills vs Sales)")
    void resolveEffectiveTerm_contactOverridesOrganizationPerSide() {
        Organization org = new Organization();
        org.setPaymentTerms(new PaymentTermsEmb(
                new PaymentTermsEmb.Term(5, PaymentTermTypes.OFCURRENTMONTH),
                new PaymentTermsEmb.Term(20, PaymentTermTypes.OFFOLLOWINGMONTH)
        ));

        Contact contact = new Contact("Acme Partner", org);
        // Override only sales; bills left unset so it falls back to organization default
        contact.setPaymentTerms(new PaymentTermsEmb(
                null,
                new PaymentTermsEmb.Term(14, PaymentTermTypes.DAYSAFTERBILLDATE)
        ));

        PaymentTermsEmb.Term salesTerm = PaymentTermsCalculator.resolveEffectiveTerm(org, contact, false);
        PaymentTermsEmb.Term billsTerm = PaymentTermsCalculator.resolveEffectiveTerm(org, contact, true);

        assertThat(salesTerm).isEqualTo(new PaymentTermsEmb.Term(14, PaymentTermTypes.DAYSAFTERBILLDATE));
        assertThat(billsTerm).isEqualTo(new PaymentTermsEmb.Term(5, PaymentTermTypes.OFCURRENTMONTH));
    }

    @Test
    @DisplayName("validateAndNormalize rejects incomplete or out-of-range payment terms")
    void validateAndNormalize_rejectsInvalidInputs() {
        assertThatThrownBy(() -> PaymentTermsCalculator.validateAndNormalize(
                new PaymentTermsDto(new PaymentTermsDto.TermDto(0, PaymentTermTypes.OFCURRENTMONTH), null), true))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("between 1 and 31");

        assertThatThrownBy(() -> PaymentTermsCalculator.validateAndNormalize(
                new PaymentTermsDto(null, new PaymentTermsDto.TermDto(32, PaymentTermTypes.OFFOLLOWINGMONTH)), true))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("between 1 and 31");

        assertThatThrownBy(() -> PaymentTermsCalculator.validateAndNormalize(
                new PaymentTermsDto(new PaymentTermsDto.TermDto(-1, PaymentTermTypes.DAYSAFTERBILLDATE), null), true))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("between 0 and 365");

        assertThatThrownBy(() -> PaymentTermsCalculator.validateAndNormalize(
                new PaymentTermsDto(new PaymentTermsDto.TermDto(15, null), null), true))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("type is required");

        assertThatThrownBy(() -> PaymentTermsCalculator.validateAndNormalize(
                new PaymentTermsDto(null, new PaymentTermsDto.TermDto(null, PaymentTermTypes.DAYSAFTERBILLDATE)), true))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("day is required");
    }
}
