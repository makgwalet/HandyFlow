package za.co.handyflow.platform.projects.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

class ChangeInvoiceRulesTest {
    static final BigDecimal P = new BigDecimal("115000");

    private static String code(String status, boolean dispute, BigDecimal price, boolean client, boolean done) {
        return ChangeInvoiceRules.check(status, dispute, price, client, done).map(ChangeInvoiceRules.Refusal::code).orElse("OK");
    }

    @Test
    void anApprovedPricedChangeWithAClientCanBeInvoiced() {
        assertEquals("OK", code("APPROVED", false, P, true, false));
    }

    @Test
    void refusesEachWrongCase() {
        assertEquals("ALREADY_INVOICED", code("APPROVED", false, P, true, true));
        assertEquals("NOT_APPROVED", code("SUBMITTED", false, P, true, false));
        assertEquals("CLIENT_DISPUTE_OPEN", code("APPROVED", true, P, true, false));
        assertEquals("NOTHING_TO_INVOICE", code("APPROVED", false, BigDecimal.ZERO, true, false));
        assertEquals("SAVING_IS_A_CREDIT", code("APPROVED", false, new BigDecimal("-12400"), true, false));
        assertEquals("NO_CLIENT", code("APPROVED", false, P, false, false));
    }

    @Test
    void anInvoiceIsNeverRaisedTwice() {
        assertEquals("ALREADY_INVOICED", code("DRAFT", false, null, false, true));
    }

    @Test
    void lineSaysWhichVariationAndRevision() {
        assertEquals("Variation CO-003 (revision 2) - Mezzanine", ChangeInvoiceRules.lineDescription("CO-003", 2, "Mezzanine"));
        assertEquals("Variation CO-004", ChangeInvoiceRules.lineDescription("CO-004", 1, null));
    }
}
