package za.co.handyflow.platform.crm.application.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** Reads the SQL to check the delete guard and the 360 view use real invoice statuses and the same lists as InvoiceBalanceRules. */
class Crm360WiringTest {
    private static String main(String p) throws Exception { return Files.readString(Path.of("src/main/" + p)); }

    @Test
    void theDeleteGuardNoLongerLooksForAStatusInvoicesNeverHave() throws Exception {
        String s = main("java/za/co/handyflow/platform/crm/domain/repository/CustomerRepository.java");
        int at = s.indexOf("long countUnpaidInvoices");
        String q = s.substring(s.lastIndexOf("@Query", at), at);
        assertThat(q).doesNotContain("'SENT'").contains("'ISSUED', 'PARTIALLY_PAID', 'OVERDUE'").contains("i.status = 'DRAFT'")
                .contains("i.total - i.amount_paid - i.credited_amount - i.written_off_amount > 0");
    }

    @Test
    void theViewSumsBookingsAndInvoicesSeparatelyThenJoinsOnce() throws Exception {
        String s = main("resources/db/migration/V1016__crm_customer_360_fix.sql").replaceAll("--.*", "");
        assertThat(s).contains("DROP VIEW IF EXISTS customer_360_summary").doesNotContain("COUNT(DISTINCT");
        assertThat(s.split("LEFT JOIN \\(", -1).length - 1).isEqualTo(2);
        assertThat(s).contains(") b ON b.customer_id = c.id").contains(") i ON i.customer_id = c.id");
    }

    @Test
    void theViewIgnoresDraftsAndCancelledAndSumsWhatIsOwed() throws Exception {
        String s = main("resources/db/migration/V1016__crm_customer_360_fix.sql");
        assertThat(s).contains("status NOT IN ('DRAFT', 'CANCELLED')")
                .contains("GREATEST(total - amount_paid - credited_amount - written_off_amount, 0)")
                .contains("FILTER (WHERE status IN ('ISSUED', 'PARTIALLY_PAID', 'OVERDUE'))");
        assertThat(s.replaceAll("--.*", "")).doesNotContain("'SENT'");
    }

    @Test
    void theViewKeepsTheColumnOrderTheRepositoryReadsByPosition() throws Exception {
        String s = main("resources/db/migration/V1016__crm_customer_360_fix.sql");
        String[] cols = {"AS customer_id", "AS total_bookings", "AS bookings_last_90_days", "AS last_booking_at",
                "AS total_invoices", "AS total_invoiced_amount", "AS overdue_invoices", "AS outstanding_amount"};
        int last = -1;
        for (String c : cols) { int at = s.indexOf(c, s.indexOf("CREATE VIEW")); assertThat(at).isGreaterThan(last); last = at; }
    }

    @Test
    void theSqlListsMatchTheRules() {
        assertThat(InvoiceBalanceRules.OPEN.equals(java.util.Set.of("ISSUED", "PARTIALLY_PAID", "OVERDUE"))).isTrue();
        assertThat(InvoiceBalanceRules.NOT_BILLED.equals(java.util.Set.of("DRAFT", "CANCELLED"))).isTrue();
    }
}
