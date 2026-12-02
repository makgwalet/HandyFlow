package za.co.handyflow.platform.recruitmentagency.domain.model;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyAdvertRules.Advert;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyAdvertRules.AdvertCheck;
import za.co.handyflow.platform.shared.HandyFlowException;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RecAgencyAdvertRulesTest {

    private static final String LONG_DESCRIPTION = "Run the month-end close, reconcile the bank and balance sheet accounts, and report to the finance manager.";

    /** A role with everything filled in and nothing questionable in it. */
    private static Advert complete(String description) {
        return new Advert("Senior Accountant", description, "BCom Accounting and five years in practice", "Excel, Pastel", "Power BI", "Medical aid, 13th cheque",
                null, null, null, null, "PERMANENT", new BigDecimal("45000"), new BigDecimal("60000"), null, 1,
                "HYBRID", "Sandton", true, LocalDate.now().plusDays(30), LocalDate.now().plusDays(60), 5, "BCom Accounting",
                "Mon-Fri 08:00-17:00", false, true, true);
    }

    private static Advert withText(String title, String description, String requirements, String benefits, String eeStatement, boolean designated) {
        return new Advert(title, description, requirements, "Excel", null, benefits, null, eeStatement, null, null, "PERMANENT",
                new BigDecimal("1"), new BigDecimal("2"), null, 1, "ONSITE", "Cape Town", true, null, LocalDate.now().plusDays(10), 1, "Matric",
                "08:00-17:00", designated, true, true);
    }

    private static AdvertCheck checkDescription(String text) {
        return RecAgencyAdvertRules.check(complete(text));
    }

    // ── completeness ─────────────────────────────────────────────────────────

    @Test
    void aFullyDescribedCleanRoleIsReadyWithNothingFlagged() {
        AdvertCheck c = checkDescription(LONG_DESCRIPTION);
        assertThat(c.readinessPct()).isEqualTo(100);
        assertThat(c.missing()).isEmpty();
        assertThat(c.findings()).isEmpty();
        assertThat(c.hasBlocks()).isFalse();
    }

    @Test
    void anEmptyRoleNamesEverythingCandidatesWouldAsk() {
        Advert empty = new Advert("Clerk", null, null, null, null, null, null, null, null, null, null, null, null, null, 1,
                null, null, false, null, null, null, null, null, false, true, true);
        AdvertCheck c = RecAgencyAdvertRules.check(empty);
        assertThat(c.readinessPct()).isZero();
        assertThat(c.missing()).hasSize(10).contains("Pay range", "Benefits", "Working hours", "Who at the client is hiring");
    }

    @Test
    void aShortDescriptionDoesNotCountAsWhatThePersonWillDo() {
        assertThat(checkDescription("Do accounts").missing()).contains("What the person will do");
    }

    @Test
    void halfAPayRangeIsStillMissing() {
        Advert a = complete(LONG_DESCRIPTION);
        Advert noMax = new Advert(a.title(), a.description(), a.requirements(), a.mustHaveSkills(), a.niceToHaveSkills(), a.benefits(), null, null, null, null,
                "PERMANENT", new BigDecimal("1"), null, null, 1, "HYBRID", "Sandton", true, null, LocalDate.now().plusDays(5), 5, "BCom", "hrs", false, true, true);
        assertThat(RecAgencyAdvertRules.check(noMax).missing()).containsExactly("Pay range");
    }

    @Test
    void anAgencyWithoutARegistrationNumberIsToldToAddOne() {
        Advert a = complete(LONG_DESCRIPTION);
        Advert noPea = new Advert(a.title(), a.description(), a.requirements(), a.mustHaveSkills(), a.niceToHaveSkills(), a.benefits(), null, null, null, null,
                a.employmentType(), a.salaryMin(), a.salaryMax(), null, 1, a.workArrangement(), a.location(), true, a.closingDate(), a.targetStartDate(),
                5, "BCom", "hrs", false, true, false);
        assertThat(RecAgencyAdvertRules.check(noPea).findings()).anySatisfy(f -> {
            assertThat(f.level()).isEqualTo("WARN");
            assertThat(f.text()).contains("registration number");
        });
    }

    // ── unlawful wording is blocked ──────────────────────────────────────────

    @Test
    void onlyAffirmativeActionCandidatesIsBlockedAndExplained() {
        for (String text : new String[]{"Only affirmative action candidates will be considered.", "AA candidates only", "Only EE applicants", "Non-AA candidates will not be considered"}) {
            AdvertCheck c = checkDescription(text);
            assertThat(c.hasBlocks()).as(text).isTrue();
            assertThat(c.findings().get(0).text()).contains("employment equity plan");
        }
    }

    @Test
    void namingARaceGenderOrAgeIsBlocked() {
        for (String text : new String[]{"African males only", "Only coloured candidates", "Female candidates preferred", "Must be a woman",
                "Aged 25-35", "Maximum age 35", "Younger than 40", "Candidates under the age of 30"}) {
            assertThat(checkDescription(text).hasBlocks()).as(text).isTrue();
        }
    }

    @Test
    void familyReligionHivAndDisabilityWordingIsBlocked() {
        for (String text : new String[]{"Unmarried only", "Single candidates preferred", "Not pregnant", "Christian candidates", "Must be a Muslim",
                "HIV negative", "Able-bodied", "No disabilities"}) {
            assertThat(checkDescription(text).hasBlocks()).as(text).isTrue();
        }
    }

    @Test
    void chargingTheCandidateAFeeIsBlocked() {
        for (String text : new String[]{"A registration fee applies", "Candidates must pay a fee to be listed", "Pay the fee up front", "Admin fee payable"}) {
            AdvertCheck c = checkDescription(text);
            assertThat(c.hasBlocks()).as(text).isTrue();
            assertThat(c.findings().get(0).text()).contains("Employment Services Act");
        }
    }

    @Test
    void ordinaryWordingThatSoundsSimilarIsNotFlagged() {
        for (String text : new String[]{"Aged care nurse for a frail-care facility", "Black Friday campaign manager", "Pan-African logistics coordinator",
                "A 20 years old company with a young brand", "Designated groups are encouraged to apply", "Single point of contact for suppliers",
                "Manage a team under pressure", "Work in a male-dominated industry"}) {
            assertThat(checkDescription(text).hasBlocks()).as(text).isFalse();
        }
    }

    @Test
    void everyAdvertFacingFieldIsScannedAndSaysWhichOne() {
        Advert a = withText("Foreman", "Clean description of the role and what it involves each day.", "Female candidates only", "Medical aid", null, false);
        var findings = RecAgencyAdvertRules.check(a).findings();
        assertThat(findings).anySatisfy(f -> { assertThat(f.field()).isEqualTo("requirements"); assertThat(f.level()).isEqualTo("BLOCK"); });
        assertThat(findings).anySatisfy(f -> { assertThat(f.field()).isEqualTo("title"); assertThat(f.level()).isEqualTo("WARN"); });
    }

    @Test
    void hivInTheInherentRequirementsIsBlockedToo() {
        Advert a = complete(LONG_DESCRIPTION);
        Advert b = new Advert(a.title(), a.description(), a.requirements(), a.mustHaveSkills(), a.niceToHaveSkills(), a.benefits(), null, null,
                "Must be HIV negative", null, a.employmentType(), a.salaryMin(), a.salaryMax(), null, 1, a.workArrangement(), a.location(), true,
                a.closingDate(), a.targetStartDate(), 5, "BCom", "hrs", false, true, true);
        assertThat(RecAgencyAdvertRules.check(b).findings()).anySatisfy(f -> assertThat(f.field()).isEqualTo("inherentRequirements"));
    }

    // ── softer flags ─────────────────────────────────────────────────────────

    @Test
    void ageProxiesGenderedTitlesAndHealthWordingAreWarningsNotBlocks() {
        for (String text : new String[]{"We want someone young and energetic", "Experienced salesman needed", "Must be physically fit", "South African citizens only", "Mother-tongue English"}) {
            AdvertCheck c = checkDescription(text);
            assertThat(c.hasBlocks()).as(text).isFalse();
            assertThat(c.findings()).as(text).anyMatch(f -> f.level().equals("WARN"));
        }
    }

    @Test
    void anEquityStatementIsExpectedWhenTheClientAppliesItsPlan() {
        Advert missing = withText("Clerk", LONG_DESCRIPTION, "Matric", "Medical aid", null, true);
        assertThat(RecAgencyAdvertRules.check(missing).findings()).anyMatch(f -> f.field().equals("eeStatement") && f.level().equals("WARN"));
        Advert there = withText("Clerk", LONG_DESCRIPTION, "Matric", "Medical aid", RecAgencyAdvertRules.SUGGESTED_EE_STATEMENT, true);
        assertThat(RecAgencyAdvertRules.check(there).findings()).noneMatch(f -> f.field().equals("eeStatement"));
        assertThat(RecAgencyAdvertRules.check(there).hasBlocks()).isFalse();
    }

    @Test
    void theSuggestedEquityWordingIsItselfClean() {
        assertThat(checkDescription(RecAgencyAdvertRules.SUGGESTED_EE_STATEMENT).hasBlocks()).isFalse();
        assertThat(checkDescription(RecAgencyAdvertRules.SUGGESTED_EE_STATEMENT).findings()).isEmpty();
    }

    @Test
    void excludingForeignNationalsAndVettingChecksGetNotes() {
        Advert a = complete(LONG_DESCRIPTION);
        Advert b = new Advert(a.title(), a.description(), a.requirements(), a.mustHaveSkills(), a.niceToHaveSkills(), a.benefits(), null, null, null,
                "Criminal record check", a.employmentType(), a.salaryMin(), a.salaryMax(), null, 1, a.workArrangement(), a.location(), true,
                a.closingDate(), a.targetStartDate(), 5, "BCom", "hrs", false, false, true);
        var findings = RecAgencyAdvertRules.check(b).findings();
        assertThat(findings).anyMatch(f -> f.field().equals("foreignNationalsConsidered") && f.level().equals("WARN"));
        assertThat(findings).anyMatch(f -> f.field().equals("vettingChecks") && f.level().equals("INFO") && f.text().contains("POPIA"));
    }

    @Test
    void aClosingDateInThePastIsFlagged() {
        Advert a = complete(LONG_DESCRIPTION);
        Advert b = new Advert(a.title(), a.description(), a.requirements(), a.mustHaveSkills(), a.niceToHaveSkills(), a.benefits(), null, null, null, null,
                a.employmentType(), a.salaryMin(), a.salaryMax(), null, 1, a.workArrangement(), a.location(), true, LocalDate.now().minusDays(1),
                a.targetStartDate(), 5, "BCom", "hrs", false, true, true);
        assertThat(RecAgencyAdvertRules.check(b).findings()).anyMatch(f -> f.field().equals("closingDate"));
    }

    // ── older create/edit calls ──────────────────────────────────────────────

    @Test
    void theQuickCallsRefuseFlaggedTitleOrDescription() {
        assertThat(RecAgencyAdvertRules.firstBlock("Accountant", "Male candidates only")).isPresent();
        assertThat(RecAgencyAdvertRules.firstBlock("Receptionist: female candidates only", null)).isPresent();
        assertThat(RecAgencyAdvertRules.firstBlock("Accountant", "Balance the books")).isEmpty();
        assertThat(RecAgencyAdvertRules.firstBlock(null, null)).isEmpty();
        // Softer flags do not stop the quick calls.
        assertThat(RecAgencyAdvertRules.firstBlock("Salesman", "young team")).isEmpty();
    }

    // ── saving rules ─────────────────────────────────────────────────────────

    private static void validate(String type, String min, String max, String period, String arrangement, Integer months, int headcount, Integer probation) {
        RecAgencyAdvertRules.validate(type, min == null ? null : new BigDecimal(min), max == null ? null : new BigDecimal(max), period, arrangement, months, headcount, probation);
    }

    @Test
    void sensibleRolesSave() {
        assertThatCode(() -> validate("PERMANENT", "10", "20", "MONTH", "HYBRID", null, 1, 3)).doesNotThrowAnyException();
        assertThatCode(() -> validate("CONTRACT", null, null, null, null, 6, 2, null)).doesNotThrowAnyException();
        assertThatCode(() -> validate(null, null, null, null, null, null, 1, null)).doesNotThrowAnyException();
    }

    @Test
    void obviousMistakesAreRefused() {
        assertThatThrownBy(() -> validate("FOREVER", null, null, null, null, null, 1, null)).isInstanceOf(HandyFlowException.class);
        assertThatThrownBy(() -> validate("PERMANENT", "20", "10", "MONTH", null, null, 1, null)).hasMessageContaining("lowest pay");
        assertThatThrownBy(() -> validate("PERMANENT", "-1", null, "MONTH", null, null, 1, null)).isInstanceOf(HandyFlowException.class);
        assertThatThrownBy(() -> validate("PERMANENT", null, null, "WEEK", null, null, 1, null)).isInstanceOf(HandyFlowException.class);
        assertThatThrownBy(() -> validate("PERMANENT", null, null, null, "MOON", null, 1, null)).isInstanceOf(HandyFlowException.class);
        assertThatThrownBy(() -> validate("PERMANENT", null, null, null, null, null, 0, null)).isInstanceOf(HandyFlowException.class);
        assertThatThrownBy(() -> validate("PERMANENT", null, null, null, null, null, 1, 13)).isInstanceOf(HandyFlowException.class);
    }

    @Test
    void contractLengthIsNeededForContractAndTempButNotPermanent() {
        assertThatThrownBy(() -> validate("CONTRACT", null, null, null, null, null, 1, null)).hasMessageContaining("how many months");
        assertThatThrownBy(() -> validate("TEMP", null, null, null, null, 0, 1, null)).isInstanceOf(HandyFlowException.class);
        assertThatThrownBy(() -> validate("PERMANENT", null, null, null, null, 6, 1, null)).hasMessageContaining("only applies");
    }

    // ── advert text ──────────────────────────────────────────────────────────

    @Test
    void theAdvertTextCarriesTheBriefTheRegistrationAndThePromiseOfNoFees() {
        Advert a = new Advert("Site Foreman", LONG_DESCRIPTION, "Five years on civil sites", "Reading drawings", "Code 14 licence", "Medical aid",
                null, RecAgencyAdvertRules.SUGGESTED_EE_STATEMENT, null, null, "CONTRACT", new BigDecimal("30000"), new BigDecimal("40000"), 6, 1,
                "ONSITE", "Durban", true, LocalDate.of(2027, 1, 31), null, 5, "N6 Civil", "06:00-15:00", true, true, true);
        String t = RecAgencyAdvertRules.advertText(a, "Talent Partners", "PEA-12345");
        assertThat(t).startsWith("Site Foreman");
        assertThat(t).contains("Durban · On-site · Contract, 6 months");
        assertThat(t).contains("The role").contains(LONG_DESCRIPTION).contains("What you need").contains("Must have: Reading drawings")
                .contains("At least 5 years' experience").contains("Qualification: N6 Civil").contains("Helpful to have").contains("Code 14 licence")
                .contains("Hours").contains("06:00-15:00").contains("Benefits").contains("Applications close 2027-01-31")
                .contains("equal opportunity employer");
        assertThat(t).contains("Advertised by Talent Partners, a registered private employment agency (no. PEA-12345). We never charge candidates a fee.");
        assertThat(t).doesNotContain("30000").doesNotContain("40000");
    }

    @Test
    void theAdvertTextOmitsWhatIsNotThere() {
        Advert a = withText("Clerk", null, null, null, null, false);
        String t = RecAgencyAdvertRules.advertText(a, null, null);
        assertThat(t).doesNotContain("The role").doesNotContain("Benefits").doesNotContain("registered private employment agency");
        assertThat(t).contains("Advertised by the agency.").contains("We never charge candidates a fee.");
    }

    @Test
    void anEmptySkillsBoxDoesNotLeaveAnEmptyMustHaveLine() {
        Advert a = new Advert("Clerk", null, null, "", null, null, null, null, null, null, "PERMANENT",
                null, null, null, 1, "ONSITE", "Cape Town", true, null, null, null, null,
                null, false, true, true);
        String t = RecAgencyAdvertRules.advertText(a, null, null);
        assertThat(t).doesNotContain("Must have").doesNotContain("What you need");
    }
}
