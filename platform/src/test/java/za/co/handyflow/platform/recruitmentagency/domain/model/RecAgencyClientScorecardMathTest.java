package za.co.handyflow.platform.recruitmentagency.domain.model;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyClientScorecardMath.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RecAgencyClientScorecardMathTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 2);

    private static SubmissionFact placed() { return new SubmissionFact(true, true, true, false, false, null); }
    private static SubmissionFact failed() { return new SubmissionFact(true, true, true, true, false, null); }
    private static SubmissionFact interviewedOnly() { return new SubmissionFact(true, false, false, false, false, null); }
    private static SubmissionFact rejected(String why) { return new SubmissionFact(false, false, false, false, true, why); }

    private static Scorecard score(List<RoleFact> roles, List<SubmissionFact> subs, List<InvoiceFact> inv, LocalDate lastContact, int followUps) {
        return RecAgencyClientScorecardMath.compute(TODAY, TODAY.minusDays(400), roles, subs, inv, lastContact, followUps);
    }

    @Test
    void aClientWithNothingYetShowsNothingRatherThanZeroPercent() {
        Scorecard s = score(List.of(), List.of(), List.of(), null, 0);
        assertThat(s.fillRatePct()).isNull();
        assertThat(s.interviewRatePct()).isNull();
        assertThat(s.placementRatePct()).isNull();
        assertThat(s.guaranteeFailurePct()).isNull();
        assertThat(s.avgDaysToPay()).isNull();
        assertThat(s.isNew()).isTrue();
    }

    @Test
    void fillRateIgnoresCancelledRolesAndTimeToFillAveragesTheFilledOnes() {
        Scorecard s = score(List.of(
                new RoleFact("FILLED", TODAY.minusDays(100), TODAY.minusDays(70)),   // 30 days
                new RoleFact("FILLED", TODAY.minusDays(100), TODAY.minusDays(50)),   // 50 days
                new RoleFact("OPEN", TODAY.minusDays(10), null),
                new RoleFact("CANCELLED", TODAY.minusDays(90), null)),
                List.of(), List.of(), null, 0);
        assertThat(s.rolesTotal()).isEqualTo(3);
        assertThat(s.rolesFilled()).isEqualTo(2);
        assertThat(s.rolesOpen()).isEqualTo(1);
        assertThat(s.fillRatePct()).isEqualTo(67);
        assertThat(s.avgDaysToFill()).isEqualTo(40);
    }

    @Test
    void interviewAndPlacementRatesAreOfEverythingSubmitted() {
        Scorecard s = score(List.of(), List.of(placed(), placed(), interviewedOnly(), rejected("Salary too high"), rejected("Salary too high")),
                List.of(), null, 0);
        assertThat(s.submissions()).isEqualTo(5);
        assertThat(s.interviews()).isEqualTo(3);
        assertThat(s.interviewRatePct()).isEqualTo(60);
        assertThat(s.placementRatePct()).isEqualTo(40);
    }

    @Test
    void guaranteeFailureRateIsOfPlacementsAndOnlyJudgedOnceThereAreEnough() {
        Scorecard few = score(List.of(), List.of(placed(), failed()), List.of(), null, 0);
        assertThat(few.guaranteeFailurePct()).isEqualTo(50);
        assertThat(few.signals()).noneMatch(x -> x.level().equals("RISK") && x.text().contains("guarantee"));

        Scorecard many = score(List.of(), List.of(placed(), placed(), placed(), failed()), List.of(), null, 0);
        assertThat(many.guaranteeFailurePct()).isEqualTo(25);
        assertThat(many.signals()).anyMatch(x -> x.level().equals("RISK") && x.text().contains("guarantee"));

        Scorecard clean = score(List.of(), List.of(placed(), placed(), placed(), placed()), List.of(), null, 0);
        assertThat(clean.signals()).anyMatch(x -> x.level().equals("GOOD") && x.text().contains("No placement has failed"));
    }

    @Test
    void lowInterviewRateIsFlaggedOnlyWithEnoughSubmissions() {
        Scorecard poor = score(List.of(), List.of(placed(), rejected("a"), rejected("b"), rejected("c"), rejected("d"), rejected("e")), List.of(), null, 0);
        assertThat(poor.interviewRatePct()).isEqualTo(17);
        assertThat(poor.signals()).anyMatch(x -> x.level().equals("WATCH") && x.text().contains("reach interview"));

        Scorecard small = score(List.of(), List.of(rejected("a"), rejected("b")), List.of(), null, 0);
        assertThat(small.signals()).noneMatch(x -> x.text().contains("reach interview"));
    }

    @Test
    void topRejectionReasonsAreCountedAndBlankReasonsAreNamed() {
        Scorecard s = score(List.of(), List.of(rejected("Salary too high"), rejected("Salary too high"), rejected(" "), rejected(null), rejected("Culture")),
                List.of(), null, 0);
        assertThat(s.topRejectionReasons()).hasSize(3);
        assertThat(s.topRejectionReasons().get(0)).isEqualTo(new Reason("No reason recorded", 2));
        assertThat(s.topRejectionReasons().get(1)).isEqualTo(new Reason("Salary too high", 2));
    }

    @Test
    void moneyIsNetOfCreditsAndDraftsAreLeftOut() {
        InvoiceFact paid = new InvoiceFact(new BigDecimal("1150.00"), BigDecimal.ZERO, new BigDecimal("1150.00"),
                TODAY.minusDays(60), TODAY.minusDays(30), TODAY.minusDays(40), "PAID");        // paid after 20 days
        InvoiceFact partCredited = new InvoiceFact(new BigDecimal("2300.00"), new BigDecimal("1150.00"), BigDecimal.ZERO,
                TODAY.minusDays(50), TODAY.minusDays(10), null, "SENT");                        // owes 1150, overdue
        InvoiceFact draft = new InvoiceFact(new BigDecimal("9999.00"), BigDecimal.ZERO, BigDecimal.ZERO, TODAY, TODAY.plusDays(30), null, "DRAFT");
        Scorecard s = score(List.of(), List.of(), List.of(paid, partCredited, draft), null, 0);
        assertThat(s.billed()).isEqualByComparingTo("2300.00");
        assertThat(s.collected()).isEqualByComparingTo("1150.00");
        assertThat(s.outstanding()).isEqualByComparingTo("1150.00");
        assertThat(s.avgDaysToPay()).isEqualTo(20);
        assertThat(s.overdueInvoices()).isEqualTo(1);
        assertThat(s.signals()).anyMatch(x -> x.level().equals("RISK") && x.text().contains("overdue"));
    }

    @Test
    void slowPayersAreFlagged() {
        InvoiceFact slow = new InvoiceFact(new BigDecimal("100"), BigDecimal.ZERO, new BigDecimal("100"),
                TODAY.minusDays(100), TODAY.minusDays(70), TODAY.minusDays(40), "PAID"); // 60 days
        Scorecard s = score(List.of(), List.of(), List.of(slow), null, 0);
        assertThat(s.avgDaysToPay()).isEqualTo(60);
        assertThat(s.signals()).anyMatch(x -> x.level().equals("WATCH") && x.text().contains("60 days"));
    }

    @Test
    void openRolesWithNoRecentContactAreFlagged() {
        List<RoleFact> open = List.of(new RoleFact("OPEN", TODAY.minusDays(5), null), new RoleFact("OPEN", TODAY.minusDays(8), null));
        assertThat(score(open, List.of(), List.of(), TODAY.minusDays(75), 0).signals())
                .anyMatch(x -> x.text().contains("no contact for 75 days"));
        assertThat(score(open, List.of(), List.of(), null, 0).signals())
                .anyMatch(x -> x.text().contains("no contact has been logged"));
        assertThat(score(open, List.of(), List.of(), TODAY.minusDays(5), 0).signals())
                .noneMatch(x -> x.text().contains("contact"));
    }

    @Test
    void followUpsDueAreCalledOut() {
        assertThat(score(List.of(), List.of(), List.of(), TODAY.minusDays(3), 1).signals())
                .anyMatch(x -> x.text().equals("1 follow-up is due."));
    }

    @Test
    void aClientIsNewUntilItHasAPlacementOrIsAFewMonthsOld() {
        assertThat(RecAgencyClientScorecardMath.compute(TODAY, TODAY.minusDays(30), List.of(), List.of(), List.of(), null, 0).isNew()).isTrue();
        assertThat(RecAgencyClientScorecardMath.compute(TODAY, TODAY.minusDays(30), List.of(), List.of(placed()), List.of(), null, 0).isNew()).isFalse();
        // Old, with several roles, but never a placement: still not "new", just not converting yet.
        assertThat(RecAgencyClientScorecardMath.compute(TODAY, TODAY.minusDays(300),
                List.of(new RoleFact("OPEN", TODAY.minusDays(100), null), new RoleFact("OPEN", TODAY.minusDays(50), null)),
                List.of(), List.of(), null, 0).isNew()).isFalse();
    }
}
