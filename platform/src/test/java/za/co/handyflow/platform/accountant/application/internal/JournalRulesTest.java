package za.co.handyflow.platform.accountant.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class JournalRulesTest {
    static final UUID A = UUID.randomUUID(), B = UUID.randomUUID(), OTHER = UUID.randomUUID();
    static final Set<UUID> OWN = Set.of(A, B);
    static final LocalDate DATE = LocalDate.of(2026, 11, 30);

    static JournalRules.Line dr(UUID a, String v) { return new JournalRules.Line(a, new BigDecimal(v), null); }
    static JournalRules.Line cr(UUID a, String v) { return new JournalRules.Line(a, null, new BigDecimal(v)); }
    static String check(List<JournalRules.Line> l) { return JournalRules.problem("STANDARD", DATE, 2026, 11, l, OWN); }

    @Test void goodJournal() { assertNull(check(List.of(dr(A, "100.00"), cr(B, "100")))); }
    @Test void unbalanced() { assertTrue(check(List.of(dr(A, "100"), cr(B, "90"))).startsWith("Journal is not balanced")); }
    @Test void negativeAmount() { assertTrue(check(List.of(dr(A, "-100"), cr(B, "-100"))).contains("negative")); }
    @Test void bothSides() { assertTrue(check(List.of(new JournalRules.Line(A, new BigDecimal("5"), new BigDecimal("5")), cr(B, "0.01"))).contains("not both")); }
    @Test void zeroLine() { assertTrue(check(List.of(dr(A, "0"), cr(B, "0"))).contains("enter a debit or a credit")); }
    @Test void accountOfAnotherClient() { assertTrue(check(List.of(dr(OTHER, "10"), cr(B, "10"))).contains("not in this client")); }
    @Test void dateOutsidePeriod() { assertTrue(JournalRules.problem("STANDARD", LocalDate.of(2026, 12, 1), 2026, 11, List.of(dr(A, "1"), cr(B, "1")), OWN).contains("not in period")); }
    @Test void badType() { assertTrue(JournalRules.problem("PAYROLL", DATE, 2026, 11, List.of(dr(A, "1"), cr(B, "1")), OWN).contains("Journal type")); }
    @Test void threeDecimals() { assertTrue(check(List.of(dr(A, "1.005"), cr(B, "1.005"))).contains("2 decimals")); }
}
