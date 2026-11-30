package za.co.handyflow.platform.invoicing.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.invoicing.application.internal.ReceiptListRules.Filter;
import za.co.handyflow.platform.invoicing.application.internal.ReceiptListRules.Row;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ReceiptListRulesTest {
    private static final UUID T = UUID.randomUUID(), C = UUID.randomUUID();
    private static Filter none() { return new Filter(null, null, null, null, null, false); }

    @Test void everyListIsScopedToTheCompany() {
        var w = ReceiptListRules.where(T, none());
        assertEquals("tenant_id = ?", w.sql());
        assertEquals(List.of(T), w.params());
    }

    @Test void filtersAddTheirOwnConditionsWithParameters() {
        var w = ReceiptListRules.where(T, new Filter("payment", C, LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30), "rc-7", true));
        assertTrue(w.sql().contains("kind = ?") && w.sql().contains("customer_id = ?") && w.sql().contains("received_on >= ?")
                && w.sql().contains("received_on <= ?") && w.sql().contains("amount > allocated"), w.sql());
        assertEquals(T, w.params().get(0));
        assertEquals("PAYMENT", w.params().get(1));
        assertEquals(C, w.params().get(2));
        assertEquals(7, w.params().size()); // tenant, kind, customer, from, to, 2 x text
        assertFalse(w.sql().contains("rc-7"), "text is never put into the SQL");
    }

    @Test void allMeansNoKindFilterAndAnUnknownKindIsRefused() {
        assertNull(ReceiptListRules.kindOrNull("ALL"));
        assertNull(ReceiptListRules.kindOrNull(" "));
        assertEquals("CREDIT_NOTE", ReceiptListRules.kindOrNull("credit_note"));
        assertThrows(IllegalArgumentException.class, () -> ReceiptListRules.kindOrNull("DROP TABLE"));
    }

    @Test void onlyKnownColumnsCanBeSortedOn() {
        assertEquals(" ORDER BY amount ASC, id ASC", ReceiptListRules.orderBy("amount", true));
        assertEquals(" ORDER BY received_on DESC, id DESC", ReceiptListRules.orderBy("1; DROP TABLE x", true));
        assertEquals(" ORDER BY received_on DESC, id DESC", ReceiptListRules.orderBy(null, false));
    }

    @Test void totalsAddUpWhatCameInWhatWasUsedAndWhatIsLeft() {
        var rows = List.of(
                new Row(UUID.randomUUID(), "RC-1", C, "PAYMENT", new BigDecimal("1000.00"), new BigDecimal("700.00"), new BigDecimal("300.00"), LocalDate.of(2026, 11, 1), "EFT", null),
                new Row(UUID.randomUUID(), "RC-2", C, "PAYMENT", new BigDecimal("500.00"), new BigDecimal("500.00"), BigDecimal.ZERO, LocalDate.of(2026, 11, 2), "CASH", null));
        var s = ReceiptListRules.summarise(rows);
        assertEquals(2L, s.count());
        assertEquals(new BigDecimal("1500.00"), s.received());
        assertEquals(new BigDecimal("1200.00"), s.allocated());
        assertEquals(new BigDecimal("300.00"), s.unused());
    }
}
