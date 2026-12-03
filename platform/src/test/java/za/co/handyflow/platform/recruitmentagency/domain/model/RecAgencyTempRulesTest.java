package za.co.handyflow.platform.recruitmentagency.domain.model;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RecAgencyTempRulesTest {

    private static List<BigDecimal> h(String... v) {
        return java.util.Arrays.stream(v).map(BigDecimal::new).toList();
    }

    private static final BigDecimal PAY = new BigDecimal("50"), BILL = new BigDecimal("80"), OT_AFTER = new BigDecimal("45"), MULT = new BigDecimal("1.5");

    @Test
    void aNormalWeekIsAllRegularHours() {
        var a = RecAgencyTempRules.amounts(h("8", "8", "8", "8", "8", "0", "0"), PAY, BILL, OT_AFTER, MULT, MULT);
        assertThat(a.regularHours()).isEqualByComparingTo("40");
        assertThat(a.overtimeHours()).isEqualByComparingTo("0");
        assertThat(a.payAmount()).isEqualByComparingTo("2000.00");
        assertThat(a.billAmount()).isEqualByComparingTo("3200.00");
    }

    @Test
    void hoursOverTheWeeklyThresholdAreOvertime() {
        // 50 hours: 45 regular + 5 overtime
        var a = RecAgencyTempRules.amounts(h("10", "10", "10", "10", "10", "0", "0"), PAY, BILL, OT_AFTER, MULT, MULT);
        assertThat(a.regularHours()).isEqualByComparingTo("45");
        assertThat(a.overtimeHours()).isEqualByComparingTo("5");
        assertThat(a.payAmount()).isEqualByComparingTo("2625.00");   // 45*50 + 5*50*1.5
        assertThat(a.billAmount()).isEqualByComparingTo("4200.00");  // 45*80 + 5*80*1.5
    }

    @Test
    void payAndBillCanUseDifferentMultipliers() {
        var a = RecAgencyTempRules.amounts(h("10", "10", "10", "10", "10", "0", "0"), PAY, BILL, OT_AFTER, new BigDecimal("1.5"), new BigDecimal("2"));
        assertThat(a.payAmount()).isEqualByComparingTo("2625.00");
        assertThat(a.billAmount()).isEqualByComparingTo("4400.00"); // 45*80 + 5*80*2
    }

    @Test
    void amountsAreRoundedToTheCent() {
        var a = RecAgencyTempRules.amounts(h("7.25", "0", "0", "0", "0", "0", "0"), new BigDecimal("33.33"), new BigDecimal("55.55"), OT_AFTER, MULT, MULT);
        assertThat(a.payAmount()).isEqualByComparingTo("241.64");  // 241.6425
        assertThat(a.billAmount()).isEqualByComparingTo("402.74"); // 402.7375
    }

    @Test
    void weekStartIsTheMonday() {
        assertThat(RecAgencyTempRules.weekStart(LocalDate.of(2026, 12, 3))).isEqualTo(LocalDate.of(2026, 11, 30));
        assertThat(RecAgencyTempRules.weekStart(LocalDate.of(2026, 11, 30))).isEqualTo(LocalDate.of(2026, 11, 30));
        assertThat(RecAgencyTempRules.weekStart(LocalDate.of(2026, 12, 6))).isEqualTo(LocalDate.of(2026, 11, 30));
    }

    @Test
    void hoursMustBeSevenQuarterHourValuesUpTo24() {
        RecAgencyTempRules.checkHours(h("8", "8.25", "0", "0", "0", "0", "24"));
        assertThatThrownBy(() -> RecAgencyTempRules.checkHours(h("8", "8"))).hasMessageContaining("seven days");
        assertThatThrownBy(() -> RecAgencyTempRules.checkHours(h("8", "8", "8", "8", "8", "8", "24.25"))).hasMessageContaining("between 0 and 24");
        assertThatThrownBy(() -> RecAgencyTempRules.checkHours(h("-1", "0", "0", "0", "0", "0", "0"))).hasMessageContaining("between 0 and 24");
        assertThatThrownBy(() -> RecAgencyTempRules.checkHours(h("8.1", "0", "0", "0", "0", "0", "0"))).hasMessageContaining("quarter");
        assertThatThrownBy(() -> RecAgencyTempRules.checkHours(null)).hasMessageContaining("seven days");
    }

    @Test
    void hoursOutsideTheAssignmentDatesAreFound() {
        LocalDate monday = LocalDate.of(2026, 11, 30);
        var hours = h("8", "8", "8", "8", "8", "0", "0");
        assertThat(RecAgencyTempRules.firstDayOutside(monday, hours, LocalDate.of(2026, 11, 1), null)).isNull();
        // assignment starts Wednesday: Monday's hours are outside
        assertThat(RecAgencyTempRules.firstDayOutside(monday, hours, LocalDate.of(2026, 12, 2), null)).isEqualTo(monday);
        // ends Wednesday: Thursday's hours are outside
        assertThat(RecAgencyTempRules.firstDayOutside(monday, hours, LocalDate.of(2026, 11, 1), LocalDate.of(2026, 12, 2))).isEqualTo(LocalDate.of(2026, 12, 3));
        // days with no hours never count
        assertThat(RecAgencyTempRules.firstDayOutside(monday, h("0", "0", "0", "0", "8", "0", "0"), LocalDate.of(2026, 12, 4), null)).isNull();
    }

    @Test
    void termsAreChecked() {
        RecAgencyTempRules.checkTerms(PAY, BILL, OT_AFTER, MULT, MULT);
        assertThatThrownBy(() -> RecAgencyTempRules.checkTerms(PAY, new BigDecimal("40"), OT_AFTER, MULT, MULT)).hasMessageContaining("lose money");
        assertThatThrownBy(() -> RecAgencyTempRules.checkTerms(new BigDecimal("-1"), BILL, OT_AFTER, MULT, MULT)).hasMessageContaining("Pay rate");
        assertThatThrownBy(() -> RecAgencyTempRules.checkTerms(PAY, BigDecimal.ZERO, OT_AFTER, MULT, MULT)).hasMessageContaining("Bill rate");
        assertThatThrownBy(() -> RecAgencyTempRules.checkTerms(PAY, BILL, BigDecimal.ZERO, MULT, MULT)).hasMessageContaining("Overtime after");
        assertThatThrownBy(() -> RecAgencyTempRules.checkTerms(PAY, BILL, OT_AFTER, new BigDecimal("0.9"), MULT)).hasMessageContaining("multipliers");
        assertThatThrownBy(() -> RecAgencyTempRules.checkTerms(PAY, BILL, OT_AFTER, MULT, new BigDecimal("3.5"))).hasMessageContaining("multipliers");
    }

    @Test
    void onlyDraftOrRejectedWeeksAreEditable() {
        assertThat(RecAgencyTempRules.editable("DRAFT")).isTrue();
        assertThat(RecAgencyTempRules.editable("REJECTED")).isTrue();
        assertThat(RecAgencyTempRules.editable("SUBMITTED")).isFalse();
        assertThat(RecAgencyTempRules.editable("APPROVED")).isFalse();
    }

    @Test
    void invoiceDescriptionNamesTheWeeksAndHours() {
        var m = new java.util.LinkedHashMap<String, BigDecimal>();
        m.put("Sipho Dlamini", new BigDecimal("40.00"));
        m.put("Thandi Nkosi", new BigDecimal("32.5"));
        assertThat(RecAgencyTempRules.invoiceDescription(LocalDate.of(2026, 11, 23), LocalDate.of(2026, 11, 30), m))
                .isEqualTo("Temp staffing, 23 Nov 2026 to 6 Dec 2026: Sipho Dlamini (40 h), Thandi Nkosi (32.5 h)");
    }

    @Test
    void aLongInvoiceDescriptionIsCutToFit() {
        var m = new java.util.LinkedHashMap<String, BigDecimal>();
        for (int i = 0; i < 60; i++) m.put("Temp Worker Number " + i, BigDecimal.TEN);
        String d = RecAgencyTempRules.invoiceDescription(LocalDate.of(2026, 11, 23), LocalDate.of(2026, 11, 30), m);
        assertThat(d.length()).isLessThanOrEqualTo(500);
        assertThat(d).endsWith("...");
    }
}
