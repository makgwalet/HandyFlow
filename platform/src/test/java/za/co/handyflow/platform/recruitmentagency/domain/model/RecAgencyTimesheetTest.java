package za.co.handyflow.platform.recruitmentagency.domain.model;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RecAgencyTimesheetTest {

    private static List<BigDecimal> hours(String monday) {
        return List.of(new BigDecimal(monday), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
    }

    private RecAgencyTimesheet sheet() {
        return RecAgencyTimesheet.start(UUID.randomUUID(), UUID.randomUUID(), LocalDate.of(2026, 11, 30));
    }

    private static final RecAgencyTempRules.Amounts AMOUNTS = new RecAgencyTempRules.Amounts(new BigDecimal("8"), BigDecimal.ZERO, new BigDecimal("400.00"), new BigDecimal("640.00"));

    @Test
    void aWeekGoesDraftSubmittedApproved() {
        var t = sheet();
        t.saveHours(hours("8"), "note");
        t.submit();
        assertThat(t.getStatus()).isEqualTo("SUBMITTED");
        t.approve("Boss", AMOUNTS);
        assertThat(t.getStatus()).isEqualTo("APPROVED");
        assertThat(t.getPayAmount()).isEqualByComparingTo("400.00");
        assertThat(t.getBillAmount()).isEqualByComparingTo("640.00");
        assertThat(t.getDecidedByName()).isEqualTo("Boss");
    }

    @Test
    void anEmptyWeekCannotBeSubmitted() {
        var t = sheet();
        assertThatThrownBy(t::submit).hasMessageContaining("no hours");
    }

    @Test
    void aSubmittedOrApprovedWeekCannotBeChanged() {
        var t = sheet();
        t.saveHours(hours("8"), null);
        t.submit();
        assertThatThrownBy(() -> t.saveHours(hours("9"), null)).isInstanceOf(IllegalStateException.class);
        t.approve("Boss", AMOUNTS);
        assertThatThrownBy(() -> t.saveHours(hours("9"), null)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(t::submit).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void onlyASubmittedWeekCanBeApprovedOrSentBack() {
        var t = sheet();
        t.saveHours(hours("8"), null);
        assertThatThrownBy(() -> t.approve("Boss", AMOUNTS)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> t.reject("Boss", "wrong")).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void sendingBackNeedsAReasonAndLetsTheWeekBeCorrected() {
        var t = sheet();
        t.saveHours(hours("8"), null);
        t.submit();
        assertThatThrownBy(() -> t.reject("Boss", " ")).isInstanceOf(IllegalArgumentException.class);
        t.reject("Boss", "Thursday looks wrong");
        assertThat(t.getStatus()).isEqualTo("REJECTED");
        assertThat(t.getRejectReason()).isEqualTo("Thursday looks wrong");
        t.saveHours(hours("7.5"), null);
        assertThat(t.getStatus()).isEqualTo("DRAFT");
        assertThat(t.getRejectReason()).isNull();
        t.submit();
        assertThat(t.getStatus()).isEqualTo("SUBMITTED");
    }

    @Test
    void anApprovedWeekCanBeInvoicedOnlyOnce() {
        var t = sheet();
        t.saveHours(hours("8"), null);
        assertThatThrownBy(() -> t.markInvoiced(UUID.randomUUID())).isInstanceOf(IllegalStateException.class);
        t.submit();
        assertThatThrownBy(() -> t.markInvoiced(UUID.randomUUID())).isInstanceOf(IllegalStateException.class);
        t.approve("Boss", AMOUNTS);
        UUID inv = UUID.randomUUID();
        t.markInvoiced(inv);
        assertThat(t.getInvoiceId()).isEqualTo(inv);
        assertThatThrownBy(() -> t.markInvoiced(UUID.randomUUID())).hasMessageContaining("already been invoiced");
    }

    @Test
    void aClientCanConfirmASubmittedWeekAndChangeTheirMind() {
        var t = sheet();
        t.saveHours(hours("8"), null);
        assertThatThrownBy(() -> t.clientConfirm("Pat")).isInstanceOf(IllegalStateException.class);
        t.submit();
        t.clientDispute("Pat", "Only 6 hours on Monday");
        assertThat(t.getClientResponse()).isEqualTo("DISPUTED");
        t.clientConfirm("Pat");
        assertThat(t.getClientResponse()).isEqualTo("CONFIRMED");
        assertThat(t.getClientComment()).isNull();
        assertThat(t.getClientResponseName()).isEqualTo("Pat");
    }

    @Test
    void aDisputeNeedsAComment() {
        var t = sheet();
        t.saveHours(hours("8"), null);
        t.submit();
        assertThatThrownBy(() -> t.clientDispute("Pat", " ")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> t.clientDispute("Pat", "x".repeat(501))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aDisputedWeekCannotBeApprovedUntilTheHoursAreCorrectedAndResubmitted() {
        var t = sheet();
        t.saveHours(hours("8"), null);
        t.submit();
        t.clientDispute("Pat", "Wrong hours");
        assertThatThrownBy(() -> t.approve("Sam", AMOUNTS)).isInstanceOf(IllegalStateException.class).hasMessageContaining("disputed");
        t.reject("Sam", "Client disputes");
        t.saveHours(hours("6"), null);
        assertThat(t.getClientResponse()).isNull();
        t.submit();
        t.approve("Sam", AMOUNTS);
        assertThat(t.getStatus()).isEqualTo("APPROVED");
    }

    @Test
    void aConfirmedWeekCanBeApprovedAndNoLongerAnswered() {
        var t = sheet();
        t.saveHours(hours("8"), null);
        t.submit();
        t.clientConfirm("Pat");
        t.approve("Sam", AMOUNTS);
        assertThat(t.getClientResponse()).isEqualTo("CONFIRMED");
        assertThatThrownBy(() -> t.clientDispute("Pat", "Too late")).isInstanceOf(IllegalStateException.class);
    }
}
