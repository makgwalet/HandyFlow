package za.co.handyflow.platform.insurance.domain.model;

import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class PostingRulesTest {
    private static final UUID A = UUID.randomUUID(), B = UUID.randomUUID();

    @Test void both_accounts_are_needed_only_when_on() {
        assertNull(PostingRules.configProblem(false, null, null));
        assertNotNull(PostingRules.configProblem(true, null, B));
        assertNotNull(PostingRules.configProblem(true, A, null));
        assertNull(PostingRules.configProblem(true, A, B));
    }

    @Test void only_money_is_posted() {
        assertTrue(PostingRules.worthPosting(new BigDecimal("0.01")));
        assertFalse(PostingRules.worthPosting(BigDecimal.ZERO));
        assertFalse(PostingRules.worthPosting(null));
    }

    @Test void description_names_the_policy_and_date() {
        assertEquals("Insurance premium P-1 (Santam), due 2026-12-31", PostingRules.description("P-1", "Santam", LocalDate.of(2026, 12, 31)));
        assertEquals("Insurance premium P-1, due 2026-12-31", PostingRules.description("P-1", " ", LocalDate.of(2026, 12, 31)));
    }

    @Test void only_a_posted_journal_counts_as_in_the_ledger() {
        assertEquals("POSTED", PostingRules.statusOf("POSTED"));
        assertEquals("WAITING", PostingRules.statusOf("DRAFT"));
        assertEquals("WAITING", PostingRules.statusOf(null));
    }

    @Test void unpay_is_refused_while_the_journal_is_live() {
        assertNull(PostingRules.unpayProblem(null, null, true));
        assertNull(PostingRules.unpayProblem("POSTED", "JNL-1", false));
        assertEquals("This payment was posted to Accounts as journal JNL-1. Reverse that journal in Accounting first, then put the payment back as unpaid.", PostingRules.unpayProblem("POSTED", "JNL-1", true));
        assertNotNull(PostingRules.unpayProblem("FAILED", null, true));
    }

    @Test void retry_rules() {
        assertNotNull(PostingRules.retryProblem(false, "PAID", null));
        assertNotNull(PostingRules.retryProblem(true, "DUE", null));
        assertNotNull(PostingRules.retryProblem(true, "PAID", "POSTED"));
        assertNotNull(PostingRules.retryProblem(true, "PAID", "WAITING"));
        assertNull(PostingRules.retryProblem(true, "PAID", "FAILED"));
        assertNull(PostingRules.retryProblem(true, "PAID", null));
    }
}
