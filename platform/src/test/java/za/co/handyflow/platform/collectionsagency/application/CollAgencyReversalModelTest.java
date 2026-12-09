package za.co.handyflow.platform.collectionsagency.application;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.collectionsagency.domain.model.CollAgencyDebtorAccount;
import za.co.handyflow.platform.collectionsagency.domain.model.CollAgencyTrustTransaction;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class CollAgencyReversalModelTest {

    private static BigDecimal d(String s) { return new BigDecimal(s); }

    @Test
    void reversalRowPointsAtReceiptAndNeedsReason() {
        UUID t = UUID.randomUUID(), c = UUID.randomUUID(), a = UUID.randomUUID();
        var receipt = CollAgencyTrustTransaction.receipt(t, c, a, d("250.00"), LocalDate.now(), "R1", null, null);
        var rev = CollAgencyTrustTransaction.reversal(receipt, "Wrong debtor", LocalDate.now(), null);
        assertEquals("REVERSAL", rev.getTransactionType());
        assertEquals(receipt.getId(), rev.getReversesTransactionId());
        assertEquals(a, rev.getDebtorAccountId());
        assertThrows(IllegalArgumentException.class, () -> CollAgencyTrustTransaction.reversal(receipt, "", LocalDate.now(), null));
        assertThrows(IllegalArgumentException.class, () -> CollAgencyTrustTransaction.reversal(rev, "x", LocalDate.now(), null));
    }

    @Test
    void reversingPaymentReopensRecoveredAccountAndCapsAtOriginal() {
        var acc = CollAgencyDebtorAccount.create(UUID.randomUUID(), UUID.randomUUID(), null, "A1", "Debtor", null,
                null, null, null, "Creditor", null, d("1000.00"), LocalDate.now(), null);
        acc.applyPayment(d("1500.00")); // overpayment clamps to zero, RECOVERED
        assertEquals("RECOVERED", acc.getStatus());
        acc.reversePayment(d("1500.00"));
        assertEquals(0, acc.getCurrentBalance().compareTo(d("1000.00")));
        assertEquals("IN_PROGRESS", acc.getStatus());
        assertNull(acc.getClosedDate());
    }
}
