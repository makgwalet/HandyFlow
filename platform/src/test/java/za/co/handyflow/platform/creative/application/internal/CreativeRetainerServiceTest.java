package za.co.handyflow.platform.creative.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.creative.domain.model.CreJob;
import za.co.handyflow.platform.creative.domain.model.CreRetainer;
import za.co.handyflow.platform.creative.domain.model.CreRetainerPeriod;
import za.co.handyflow.platform.creative.domain.repository.CreJobRepository;
import za.co.handyflow.platform.creative.domain.repository.CreRetainerPeriodRepository;
import za.co.handyflow.platform.creative.domain.repository.CreRetainerRepository;
import za.co.handyflow.platform.creative.domain.repository.CreTimeEntryRepository;
import za.co.handyflow.platform.invoicing.application.InvoicingFacade;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CreativeRetainerServiceTest {

    @Mock private CreRetainerRepository retainerRepo;
    @Mock private CreRetainerPeriodRepository periodRepo;
    @Mock private CreJobRepository jobRepo;
    @Mock private CreTimeEntryRepository timeRepo;
    @Mock private InvoicingFacade invoicing;
    @Mock private AuditTrailFacade auditTrail;

    private CreativeRetainerService service;
    private final TenantId tenant = TenantId.of(UUID.randomUUID());
    private final UUID customer = UUID.randomUUID();
    private final UUID userId = UUID.randomUUID();
    private CreRetainer retainer;
    private LocalDate lastMonth;

    @BeforeEach
    void setUp() {
        service = new CreativeRetainerService(retainerRepo, periodRepo, jobRepo, timeRepo, invoicing, auditTrail);
        LocalDate today = LocalDate.now(ZoneId.of("Africa/Johannesburg"));
        lastMonth = today.withDayOfMonth(1).minusMonths(1);
        retainer = CreRetainer.create(tenant, customer, "Acme", "Social media retainer", new BigDecimal("10000"), new BigDecimal("10"),
                new BigDecimal("600"), lastMonth.minusMonths(3), null, null, userId);
        lenient().when(retainerRepo.findByIdAndTenantId(retainer.getId(), tenant)).thenReturn(Optional.of(retainer));
        lenient().when(periodRepo.findByRetainerIdOrderByPeriodDesc(any())).thenReturn(List.of());
        lenient().when(periodRepo.findByRetainerIdAndPeriod(any(), any())).thenReturn(Optional.empty());
        lenient().when(invoicing.vatTreatment(eq(tenant), any())).thenReturn(new InvoicingFacade.VatTreatment(true, new BigDecimal("15"), true, null));
        lenient().when(invoicing.createDraftInvoice(eq(tenant), any())).thenReturn(
                new InvoicingFacade.DraftInvoiceResult(UUID.randomUUID(), "INV-0001", BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO));
    }

    private void usage(String hours) {
        when(timeRepo.hoursForRetainer(eq(tenant), eq(retainer.getId()), any(), any())).thenReturn(new BigDecimal(hours));
    }

    @Test @DisplayName("Billing a finished month raises a draft invoice with the fee and the extra hours, and records the month")
    void billsFeeAndOverage() {
        usage("12.5");
        service.bill(tenant, retainer.getId(), lastMonth.toString().substring(0, 7), userId);

        ArgumentCaptor<InvoicingFacade.DraftInvoice> inv = ArgumentCaptor.forClass(InvoicingFacade.DraftInvoice.class);
        verify(invoicing).createDraftInvoice(eq(tenant), inv.capture());
        assertThat(inv.getValue().customerId()).isEqualTo(customer);
        assertThat(inv.getValue().lines()).hasSize(2);
        assertThat(inv.getValue().lines().get(0).unitPrice()).isEqualByComparingTo("10000");
        assertThat(inv.getValue().lines().get(1).quantity()).isEqualByComparingTo("2.5");
        assertThat(inv.getValue().lines().get(1).unitPrice()).isEqualByComparingTo("600");
        assertThat(inv.getValue().lines().get(1).vatRate()).isEqualByComparingTo("15");

        ArgumentCaptor<CreRetainerPeriod> saved = ArgumentCaptor.forClass(CreRetainerPeriod.class);
        verify(periodRepo).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getOverageAmount()).isEqualByComparingTo("1500.00");
        assertThat(saved.getValue().getPeriod()).isEqualTo(lastMonth);
    }

    @Test @DisplayName("A month within the included hours is invoiced as the fee alone")
    void billsFeeOnly() {
        usage("8");
        service.bill(tenant, retainer.getId(), lastMonth.toString().substring(0, 7), userId);
        ArgumentCaptor<InvoicingFacade.DraftInvoice> inv = ArgumentCaptor.forClass(InvoicingFacade.DraftInvoice.class);
        verify(invoicing).createDraftInvoice(eq(tenant), inv.capture());
        assertThat(inv.getValue().lines()).hasSize(1);
    }

    @Test @DisplayName("A month that is already invoiced is refused and nothing is raised")
    void alreadyBilled() {
        when(periodRepo.findByRetainerIdAndPeriod(retainer.getId(), lastMonth)).thenReturn(Optional.of(
                CreRetainerPeriod.create(tenant, retainer.getId(), lastMonth, BigDecimal.TEN, null, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, UUID.randomUUID(), "INV-1", userId)));
        assertThatThrownBy(() -> service.bill(tenant, retainer.getId(), lastMonth.toString().substring(0, 7), userId))
                .isInstanceOf(HandyFlowException.class).extracting("status").isEqualTo(HttpStatus.CONFLICT);
        verify(invoicing, never()).createDraftInvoice(any(), any());
    }

    @Test @DisplayName("The current month cannot be invoiced until it has ended")
    void openMonth() {
        String thisMonth = LocalDate.now(ZoneId.of("Africa/Johannesburg")).toString().substring(0, 7);
        assertThatThrownBy(() -> service.bill(tenant, retainer.getId(), thisMonth, userId))
                .isInstanceOf(HandyFlowException.class).hasMessageContaining("has not ended");
        verify(invoicing, never()).createDraftInvoice(any(), any());
    }

    @Test @DisplayName("A month before the retainer started is refused")
    void beforeStart() {
        String early = retainer.getStartDate().minusMonths(2).toString().substring(0, 7);
        assertThatThrownBy(() -> service.bill(tenant, retainer.getId(), early, userId))
                .isInstanceOf(HandyFlowException.class).hasMessageContaining("outside");
    }

    @Test @DisplayName("A bad month is a 400")
    void badPeriod() {
        assertThatThrownBy(() -> service.bill(tenant, retainer.getId(), "soon", userId))
                .isInstanceOf(HandyFlowException.class).extracting("status").isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test @DisplayName("Only the retainer's own customer's jobs can be linked")
    void linkWrongCustomer() {
        CreJob job = CreJob.create(tenant, UUID.randomUUID(), "Other", null, "Poster", "DESIGN", null, null, "NORMAL", null, null, null, null, null, userId);
        when(jobRepo.findByIdAndTenantId(job.getId(), tenant)).thenReturn(Optional.of(job));
        assertThatThrownBy(() -> service.linkJob(tenant, retainer.getId(), job.getId()))
                .isInstanceOf(HandyFlowException.class).extracting("status").isEqualTo(HttpStatus.CONFLICT);
        verify(jobRepo, never()).save(any());
    }

    @Test @DisplayName("A job for the same customer can be linked and unlinked")
    void linkAndUnlink() {
        CreJob job = CreJob.create(tenant, customer, "Acme", null, "Poster", "DESIGN", null, null, "NORMAL", null, null, null, null, null, userId);
        when(jobRepo.findByIdAndTenantId(job.getId(), tenant)).thenReturn(Optional.of(job));
        service.linkJob(tenant, retainer.getId(), job.getId());
        assertThat(job.getRetainerId()).isEqualTo(retainer.getId());
        service.unlinkJob(tenant, retainer.getId(), job.getId());
        assertThat(job.getRetainerId()).isNull();
    }
}
