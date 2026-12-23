package za.co.handyflow.platform.crm.application.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.crm.application.internal.ConvertMatchRules.Candidate;

class ConvertMatchRulesTest {
    private static final UUID LEAD = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID A = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID B = UUID.fromString("00000000-0000-0000-0000-00000000000b");
    private static final UUID C = UUID.fromString("00000000-0000-0000-0000-00000000000c");

    private static Throwable thrown(Runnable r) { try { r.run(); return null; } catch (RuntimeException e) { return e; } }
    private static boolean never(String a, String b) { return false; }
    private static boolean jw(String a, String b) { return CustomerNameSimilarityChecker.jaroWinkler(a, b) >= CustomerNameSimilarityChecker.THRESHOLD; }
    private static Candidate lead(String name, String phone, String tax) { return new Candidate(LEAD, name, phone, tax); }
    private static List<ConvertMatchRules.Match> find(Candidate l, List<Candidate> cs) { return ConvertMatchRules.find(l, cs, Set.of(), ConvertMatchRulesTest::never); }

    @Test
    void nothingMatchesWhenNothingIsShared() {
        assertThat(find(lead("Tau Mining", "0821234567", "4123456789"), List.of(new Candidate(A, "Cape Wines", "0731112222", "9999999999"))).isEmpty()).isTrue();
    }

    @Test
    void thePhoneMatchesWhateverTheFormatting() {
        var m = find(lead("Tau Mining", "082 123 4567", null), List.of(new Candidate(A, "Someone Else", "+27 82 123 4567", null)));
        assertThat(m.size()).isEqualTo(1);
        assertThat(m.get(0).reasons()).isEqualTo(List.of(DuplicateMatcher.SAME_PHONE));
    }

    @Test
    void theVatNumberMatches() {
        var m = find(lead("Tau Mining", null, "4123 456 789"), List.of(new Candidate(A, "Other Name", null, "4123456789")));
        assertThat(m.get(0).reasons()).isEqualTo(List.of(DuplicateMatcher.SAME_TAX));
    }

    @Test
    void theSameNameMatchesIgnoringCompanyEndings() {
        var m = find(lead("Tau Mining (Pty) Ltd", null, null), List.of(new Candidate(A, "tau mining", null, null)));
        assertThat(m.get(0).reasons()).isEqualTo(List.of(DuplicateMatcher.SAME_NAME));
    }

    @Test
    void aVerySimilarNameMatchesOnlyThroughTheComparison() {
        var cs = List.of(new Candidate(A, "Cape Harvest Wine", null, null));
        assertThat(find(lead("Cape Harvest Wines", null, null), cs).isEmpty()).isTrue();
        var m = ConvertMatchRules.find(lead("Cape Harvest Wines", null, null), cs, Set.of(), ConvertMatchRulesTest::jw);
        assertThat(m.get(0).reasons()).isEqualTo(List.of(DuplicateMatcher.SIMILAR_NAME));
    }

    @Test
    void shortNamesNeverMatchByLooks() {
        assertThat(ConvertMatchRules.find(lead("AB", null, null), List.of(new Candidate(A, "AC", null, null)), Set.of(), (a, b) -> true).isEmpty()).isTrue();
    }

    @Test
    void namesThatAreEmptyOrTooShortAfterCleaningNeverMatchAsTheSameName() {
        // "Pty Ltd" and "Co" both clean to nothing; two nothings are not the same customer.
        assertThat(find(lead("Pty Ltd", null, null), List.of(new Candidate(A, "Co", null, null))).isEmpty()).isTrue();
        assertThat(find(lead("Ab", null, null), List.of(new Candidate(A, "ab", null, null))).isEmpty()).isTrue();
    }

    @Test
    void tooFewDigitsOrTooShortATaxNumberIsNotEvidence() {
        assertThat(find(lead("X Y Z", "12345", "ab12"), List.of(new Candidate(A, "Q W E", "12345", "ab12"))).isEmpty()).isTrue();
    }

    @Test
    void aDismissedPairAndTheLeadItselfAreLeftOut() {
        var cs = List.of(new Candidate(A, "Tau Mining", "0821234567", null), new Candidate(LEAD, "Tau Mining", "0821234567", null));
        var dismissed = Set.of(DuplicateMatcher.pairKey(LEAD, A));
        assertThat(ConvertMatchRules.find(lead("Tau Mining", "0821234567", null), cs, dismissed, ConvertMatchRulesTest::never).isEmpty()).isTrue();
        assertThat(ConvertMatchRules.find(lead("Tau Mining", "0821234567", null), cs, Set.of(), ConvertMatchRulesTest::never).size()).isEqualTo(1);
    }

    @Test
    void strongestEvidenceFirstAndAtMostFiveListed() {
        var cs = new java.util.ArrayList<Candidate>();
        cs.add(new Candidate(A, "Tau Mining", null, null));            // name only
        cs.add(new Candidate(B, "Zed", "0821234567", null));           // phone
        cs.add(new Candidate(C, "Yan", null, "4123456789"));           // vat
        var m = find(lead("Tau Mining", "0821234567", "4123456789"), cs);
        assertThat(m.get(0).id()).isEqualTo(C); assertThat(m.get(1).id()).isEqualTo(B); assertThat(m.get(2).id()).isEqualTo(A);
        for (int i = 0; i < 10; i++) cs.add(new Candidate(UUID.randomUUID(), "N" + i, "0821234567", null));
        assertThat(find(lead("Tau Mining", "0821234567", "4123456789"), cs).size()).isEqualTo(5);
    }

    @Test
    void noMatchNeedsNoReasonAndIgnoresOne() {
        assertThat(ConvertMatchRules.checkOverride(List.of(), null)).isNull();
        assertThat(ConvertMatchRules.checkOverride(List.of(), "because")).isNull();
    }

    @Test
    void aMatchNeedsAWrittenReason() {
        var one = List.of(new ConvertMatchRules.Match(A, "Tau Mining", List.of(DuplicateMatcher.SAME_PHONE)));
        for (String blank : new String[]{null, "", "   "}) {
            Throwable t = thrown(() -> ConvertMatchRules.checkOverride(one, blank));
            assertThat(t instanceof IllegalStateException).isTrue();
            assertThat(t.getMessage().startsWith(ConvertMatchRules.MATCH_START)).isTrue();
            assertThat(t.getMessage().contains("'Tau Mining'. Open the existing customer")).isTrue();
        }
        var two = List.of(one.get(0), new ConvertMatchRules.Match(B, "Other", List.of(DuplicateMatcher.SAME_NAME)));
        assertThat(thrown(() -> ConvertMatchRules.checkOverride(two, null)).getMessage().contains("'Tau Mining' and 1 more.")).isTrue();
        assertThat(ConvertMatchRules.checkOverride(one, "  Different branch  ")).isEqualTo("Different branch");
        assertThat(thrown(() -> ConvertMatchRules.checkOverride(one, "x".repeat(501))) instanceof IllegalArgumentException).isTrue();
        assertThat(ConvertMatchRules.checkOverride(one, "x".repeat(500)).length()).isEqualTo(500);
    }

    @Test
    void theAuditLineNamesTheMatchAndTheReason() {
        var one = List.of(new ConvertMatchRules.Match(A, "Tau Mining", List.of(DuplicateMatcher.SAME_PHONE)));
        assertThat(ConvertMatchRules.auditText(List.of(), null)).isEqualTo("Lead became a customer");
        assertThat(ConvertMatchRules.auditText(one, "Different branch")).isEqualTo("Lead became a customer although it looks like 'Tau Mining'. Reason: Different branch");
    }
}
