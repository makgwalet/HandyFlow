package za.co.handyflow.platform.crm;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** Reads the source: the data-subject export covers every kind of personal data CRM holds, and the linked-records SQL is tenant-scoped. */
class CrmPopiaExportWiringTest {
    private static final Path MAIN = Path.of("src/main/java/za/co/handyflow/platform/crm");
    private static String read(String rel) throws Exception { return Files.readString(MAIN.resolve(rel)); }

    @Test
    void exportCarriesEverySectionTheAuditListed() throws Exception {
        String dto = read("dto/PopiaExportDto.java");
        for (String c : new String[]{"Origin origin", "List<ContactEntry> contacts", "List<CommunicationEntry> communications", "List<ConsentEntry> consents",
                "List<FollowUpEntry> followUps", "List<OpportunityEntry> opportunities", "Map<String, String> customFields", "List<LinkedRecord> linkedRecords"}) {
            assertThat(dto).as(c).contains(c);
        }
        String svc = read("application/internal/PopiaExportService.java");
        for (String c : new String[]{"contactRepository.findActiveByCustomer(tenantId, customerId)", "communicationRepository.findByCustomer(tenantId, customerId)",
                "consentRepository.findAllByCustomer(tenantId, customerId)", "followUpRepository.findByCustomer(tenantId, customerId)",
                "opportunityRepository.findActiveForCustomers(tenantId, List.of(customerId))", "linkedRecords.forCustomer(tenantId, customerId)", "customer.getCustomValues()"}) {
            assertThat(svc).as(c).contains(c);
        }
    }

    @Test
    void linkedRecordsSqlIsTenantScopedOnEveryTable() throws Exception {
        String s = read("application/internal/PopiaLinkedRecords.java");
        String sql = s.substring(s.indexOf("\"\"\""), s.indexOf("\"\"\"", s.indexOf("\"\"\"") + 3));
        for (String t : new String[]{"FROM quotes", "FROM invoices", "FROM bookings"}) assertThat(sql).contains(t);
        assertThat(sql.split("tenant_id = :tenant", -1).length - 1).isEqualTo(3);
        assertThat(sql.split("customer_id = :customer", -1).length - 1).isEqualTo(3);
        assertThat(sql).doesNotContain("deleted_at");
    }

    @Test
    void theTablesAndColumnsTheSqlReadsExistInTheMigrations() throws Exception {
        StringBuilder all = new StringBuilder();
        try (var files = Files.walk(Path.of("src/main/resources/db/migration"))) {
            for (Path p : files.filter(f -> f.toString().endsWith(".sql")).toList()) all.append(Files.readString(p)).append('\n');
        }
        String m = all.toString();
        for (String c : new String[]{"quote_number", "invoice_number", "booking_number", "booking_date"}) assertThat(m).as(c).contains(c);
    }
}
