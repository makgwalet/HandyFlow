package za.co.handyflow.platform.crm;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.crm.domain.model.CustomerStatus;
import za.co.handyflow.platform.crm.domain.model.CustomerType;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

/** A blocked customer gets no new quotes, invoices, schedules or bookings; everyone else is untouched. */
class CustomerGateTest {
    private static final TenantId T = TenantId.of(UUID.randomUUID());

    private static CrmFacade crmReturning(CustomerStatus status) {
        return (CrmFacade) Proxy.newProxyInstance(CrmFacade.class.getClassLoader(), new Class<?>[]{CrmFacade.class},
                (p, m, a) -> m.getName().equals("findCustomerById")
                        ? (status == null ? Optional.empty()
                        : Optional.of(new CustomerSummary((UUID) a[1], "Acme", null, null, null, null, CustomerType.CUSTOMER, status)))
                        : null);
    }

    private static boolean refused(CrmFacade crm, UUID id) {
        try { CustomerGate.requireNotBlocked(crm, T, id); return false; }
        catch (HandyFlowException e) { return CustomerGate.ERROR_CODE.equals(e.getErrorCode()) && e.getMessage().contains("Acme"); }
    }

    @Test void blockedCustomerIsRefused() { assertThat(refused(crmReturning(CustomerStatus.BLOCKED), UUID.randomUUID())).isTrue(); }

    @Test void activeAndInactiveCustomersPass() {
        assertThat(refused(crmReturning(CustomerStatus.ACTIVE), UUID.randomUUID())).isFalse();
        assertThat(refused(crmReturning(CustomerStatus.INACTIVE), UUID.randomUUID())).isFalse();
    }

    @Test void unknownCustomerNullIdAndNullFacadePassThrough() {
        assertThat(refused(crmReturning(null), UUID.randomUUID())).isFalse();
        assertThat(refused(crmReturning(CustomerStatus.BLOCKED), null)).isFalse();
        assertThat(refused(null, UUID.randomUUID())).isFalse();
    }

    private static final Path MAIN = Path.of("src/main/java/za/co/handyflow/platform");

    @Test void everyCreatePathCallsTheGate() throws Exception {
        for (String f : new String[]{
                "invoicing/application/internal/QuoteComposeService.java",
                "invoicing/application/internal/InvoiceComposeService.java",
                "invoicing/application/internal/QuoteService.java",
                "invoicing/application/internal/InvoicingFacadeImpl.java",
                "invoicing/application/internal/RecurringScheduleService.java",
                "bookings/application/internal/BookingsService.java"}) {
            assertThat(Files.readString(MAIN.resolve(f))).as(f).contains("CustomerGate.requireNotBlocked(");
        }
    }

    @Test void inactivityLooksAtBookingsAndInvoicesNotRecordEdits() throws Exception {
        String sched = Files.readString(MAIN.resolve("crm/application/internal/CustomerInactivityScheduler.java"));
        assertThat(sched).contains("findActiveWithoutActivitySince").doesNotContain("findActiveUpdatedBefore");
        String repo = Files.readString(MAIN.resolve("crm/domain/repository/CustomerRepository.java"));
        int i = repo.indexOf("findActiveWithoutActivitySince");
        String q = repo.substring(repo.lastIndexOf("@Query", i), i);
        assertThat(q).contains("FROM bookings").contains("FROM invoices").contains("created_at < :cutoff").doesNotContain("updated_at");
    }
}
