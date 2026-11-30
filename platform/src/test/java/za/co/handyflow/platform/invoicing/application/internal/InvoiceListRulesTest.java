package za.co.handyflow.platform.invoicing.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.invoicing.application.internal.InvoiceListRules.Filter;
import za.co.handyflow.platform.invoicing.application.internal.InvoiceListRules.StatusRow;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class InvoiceListRulesTest {

    private static final ZoneId SA = ZoneId.of("Africa/Johannesburg");
    private static final UUID TENANT = UUID.randomUUID();
    private static BigDecimal d(String v) { return new BigDecimal(v); }
    private static Filter f(String status, UUID customer, LocalDate from, LocalDate to, String q) { return new Filter(status, customer, from, to, q); }

    @Test void noFilterIsEmptyAndAllIsNoFilter() {
        assertTrue(f(null, null, null, null, null).isEmpty());
        assertTrue(f("ALL", null, null, null, "  ").isEmpty());
        assertTrue(f(" all ", null, null, null, null).isEmpty());
        assertFalse(f("OVERDUE", null, null, null, null).isEmpty());
        assertFalse(f(null, UUID.randomUUID(), null, null, null).isEmpty());
        assertFalse(f(null, null, LocalDate.now(), null, null).isEmpty());
        assertFalse(f(null, null, null, null, "inv").isEmpty());
    }

    @Test void statusFiltersStandForTheRightStatuses() {
        assertNull(InvoiceListRules.statuses("ALL"));
        assertNull(InvoiceListRules.statuses(null));
        assertEquals(List.of("ISSUED", "PARTIALLY_PAID", "OVERDUE"), InvoiceListRules.statuses("open"));
        assertEquals(List.of("OVERDUE"), InvoiceListRules.statuses("overdue"));
        assertEquals(List.of("WRITTEN_OFF"), InvoiceListRules.statuses("WRITTEN_OFF"));
        assertThrows(IllegalArgumentException.class, () -> InvoiceListRules.statuses("DROP TABLE"));
    }

    @Test void theTenantAndDeletedChecksAreAlwaysThere() {
        var w = InvoiceListRules.where(TENANT, f("ALL", null, null, null, null), SA);
        assertEquals("tenant_id = ? AND deleted_at IS NULL", w.sql());
        assertEquals(List.of(TENANT), w.params());
    }

    @Test void everyValueIsAParameterNeverPartOfTheSql() {
        UUID c = UUID.randomUUID();
        var w = InvoiceListRules.where(TENANT, f("open", c, LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30), "x'; DROP TABLE invoices; --"), SA);
        assertFalse(w.sql().contains("DROP"));
        assertFalse(w.sql().contains("x'"));
        assertEquals((int) w.sql().chars().filter(ch -> ch == '?').count(), w.params().size(), "one parameter per placeholder");
        assertTrue(w.sql().contains("status IN (?,?,?)"));
        assertTrue(w.sql().contains("customer_id = ?"));
        assertTrue(w.params().contains(c));
        assertEquals(1 + 3 + 1 + 2 + 4, w.params().size());
    }

    @Test void datesAreTheCompanysOwnDaysAndInclusive() {
        var w = InvoiceListRules.where(TENANT, f(null, null, LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30), null), SA);
        assertEquals(Timestamp.from(ZonedDateTime.of(2026, 11, 1, 0, 0, 0, 0, SA).toInstant()), w.params().get(1));
        assertEquals(Timestamp.from(ZonedDateTime.of(2026, 12, 1, 0, 0, 0, 0, SA).toInstant()), w.params().get(2), "the end day is included, so the limit is the start of the next day");
        assertTrue(w.sql().contains("COALESCE(issued_at, created_at) >= ?"));
        assertTrue(w.sql().contains("COALESCE(issued_at, created_at) < ?"));
    }

    @Test void searchTextIsLowercasedAndWildcardsAreLiteral() {
        assertEquals("%inv-001%", InvoiceListRules.likePattern("  INV-001 "));
        assertEquals("%50\\%\\_off%", InvoiceListRules.likePattern("50%_off"));
        assertEquals("%a\\\\b%", InvoiceListRules.likePattern("a\\b"));
        var w = InvoiceListRules.where(TENANT, f(null, null, null, null, "Acme"), SA);
        assertEquals(List.of(TENANT, "%acme%", "%acme%", "%acme%", "%acme%"), w.params());
    }

    @Test void onlyKnownColumnsCanBeSortedAndPagesNeverOverlap() {
        assertEquals(" ORDER BY total ASC NULLS LAST, id", InvoiceListRules.orderBy("total", true));
        assertEquals(" ORDER BY due_date DESC NULLS LAST, id", InvoiceListRules.orderBy("dueDate", false));
        assertEquals(" ORDER BY created_at DESC NULLS LAST, id", InvoiceListRules.orderBy(null, true), "no sort means newest first");
        assertEquals(" ORDER BY created_at DESC NULLS LAST, id", InvoiceListRules.orderBy("total; DROP TABLE x", true));
    }

    private static final List<StatusRow> ROWS = List.of(
            new StatusRow("DRAFT", 2, d("300"), d("0"), d("300")),
            new StatusRow("ISSUED", 3, d("1000"), d("0"), d("1000")),
            new StatusRow("PARTIALLY_PAID", 1, d("500"), d("200"), d("300")),
            new StatusRow("OVERDUE", 2, d("800"), d("100"), d("650")),
            new StatusRow("PAID", 4, d("2000"), d("2000"), d("0")),
            new StatusRow("CANCELLED", 1, d("999"), d("0"), d("0")),
            new StatusRow("WRITTEN_OFF", 1, d("400"), d("0"), d("0")));

    @Test void theHeadlineFiguresAddUpEveryInvoice() {
        var s = InvoiceListRules.summarise(ROWS);
        assertEquals(14L, s.total());
        assertEquals(2L, s.drafts());
        assertEquals(0, d("1950").compareTo(s.outstanding()), "issued + part paid + overdue balances: 1000 + 300 + 650");
        assertEquals(6L, s.outstandingCount());
        assertEquals(0, d("650").compareTo(s.overdueValue()));
        assertEquals(2L, s.overdueCount());
        assertEquals(4L, s.paidCount());
        assertEquals(0, d("2300").compareTo(s.collected()), "paid on everything that is not a draft or voided: 0 + 200 + 100 + 2000");
        assertEquals(0, d("4700").compareTo(s.billed()), "billed on everything that is not a draft or voided: 1000+500+800+2000+400");
        assertEquals(3L, s.byStatus().get("ISSUED"));
        assertEquals(1L, s.byStatus().get("CANCELLED"));
    }

    @Test void anEmptyCompanyHasZeroEverywhere() {
        var s = InvoiceListRules.summarise(List.of());
        assertEquals(0L, s.total());
        assertEquals(0, BigDecimal.ZERO.compareTo(s.outstanding()));
        assertTrue(s.byStatus().isEmpty());
        var nulls = InvoiceListRules.summarise(List.of(new StatusRow("OVERDUE", 1, null, null, null)));
        assertEquals(0, BigDecimal.ZERO.compareTo(nulls.overdueValue()));
    }

    // ---- wiring ----

    private static final Path MAIN = Path.of("src/main/java/za/co/handyflow/platform/invoicing");
    private static String read(String f) throws IOException { return Files.readString(MAIN.resolve(f)); }

    @Test void theUnfilteredListIsUnchangedAndAFilterUsesTheNewService() throws IOException {
        String c = read("api/InvoiceController.java");
        assertTrue(c.contains("filter.isEmpty()\n                    ? invoiceQueryService.getInvoices(tenantId, pageable)\n                    : invoiceListService.list(tenantId, filter, pageable)"));
        assertTrue(c.contains("@GetMapping(\"/summary\")"));
        assertTrue(c.substring(c.indexOf("@GetMapping(\"/summary\")")).contains("hasAuthority('INVOICE_READ')"));
        assertTrue(c.contains("\"INVALID_FILTER\""), "a bad status is a 400, not a 500");
    }

    @Test void theListIsScopedToTheCompanyAtEveryStep() throws IOException {
        String s = read("application/internal/InvoiceListService.java");
        assertTrue(s.contains("InvoiceListRules.where(tenantId.getValue()"));
        assertTrue(s.contains("FROM invoices WHERE tenant_id = ? AND deleted_at IS NULL GROUP BY status"));
        assertTrue(read("application/internal/InvoiceQueryService.java").contains("tenantId.equals(i.getTenantId()) && i.getDeletedAt() == null"),
                "an id from the query is checked again before the invoice is returned");
        assertTrue(s.contains("MAX_PAGE = 200"));
    }
}
