package za.co.handyflow.platform.fuel.application.internal;

import za.co.handyflow.platform.shared.ListRequest;
import za.co.handyflow.platform.shared.ListQuery;
import za.co.handyflow.platform.shared.ListPages;
import za.co.handyflow.platform.shared.ListPage;
import org.springframework.beans.factory.annotation.Autowired;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.crm.CrmFacade;
import za.co.handyflow.platform.crm.CustomerSummary;
import za.co.handyflow.platform.fuel.domain.model.FuelCustomerAccount;
import za.co.handyflow.platform.fuel.domain.model.FuelDelivery;
import za.co.handyflow.platform.fuel.domain.repository.FuelCustomerAccountRepository;
import za.co.handyflow.platform.fuel.domain.repository.FuelDeliveryRepository;
import za.co.handyflow.platform.fuel.dto.CreateInvoiceFromDeliveriesRequest;
import za.co.handyflow.platform.fuel.dto.InvoiceCreatedResponse;
import za.co.handyflow.platform.fuel.dto.InvoiceQueueLine;
import za.co.handyflow.platform.invoicing.application.InvoicingFacade;
import za.co.handyflow.platform.invoicing.application.InvoicingFacade.DraftInvoice;
import za.co.handyflow.platform.invoicing.application.InvoicingFacade.DraftInvoiceLine;
import za.co.handyflow.platform.invoicing.application.InvoicingFacade.DraftInvoiceResult;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * Stage 2C: "delivered, not invoiced" queue and the hand-off to Invoicing. Fuel only ever creates a DRAFT invoice;
 * issuing it (and everything after: ledger, VAT, payment) stays with Invoicing. A delivery that cannot be invoiced
 * stays in the queue with the reason.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FuelInvoicingService {

    @Autowired(required = false)
    private ListPages pages;

    private static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM yyyy");

    private final FuelDeliveryRepository deliveries;
    private final FuelCustomerAccountRepository accounts;
    private final FuelInvoicingTx tx;
    private final InvoicingFacade invoicing;
    private final CrmFacade crm;

    @Transactional(readOnly = true)
    public List<InvoiceQueueLine> queue(TenantId tenantId) {
        return queueLines(tenantId, deliveries.findNotInvoiced(tenantId));
    }

    private List<InvoiceQueueLine> queueLines(TenantId tenantId, List<FuelDelivery> found) {
        Map<UUID, String> names = new HashMap<>();
        List<InvoiceQueueLine> out = new ArrayList<>();
        for (FuelDelivery d : found) {
            String name = d.getCustomerId() == null ? null
                    : names.computeIfAbsent(d.getCustomerId(), id -> crm.findCustomerById(tenantId, id).map(CustomerSummary::name).orElse("(customer removed)"));
            out.add(new InvoiceQueueLine(d.getId(), d.getReceiptNumber(), d.getCustomerId(), name, d.getFuelType(),
                    d.getLitresDelivered(), d.getPricePerLitre(), d.getTotalAmount(), d.getDeliveredAt(), d.getInvoiceState(), d.getInvoiceError()));
        }
        return out;
    }

    /** Not transactional on purpose: each step commits on its own so a failure leaves a visible trail. */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public InvoiceCreatedResponse invoice(TenantId tenantId, CreateInvoiceFromDeliveriesRequest req) {
        return invoice(tenantId, req, null);
    }

    /** Not transactional on purpose: each step commits on its own so a failure leaves a visible trail. */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public InvoiceCreatedResponse invoice(TenantId tenantId, CreateInvoiceFromDeliveriesRequest req, UUID by) {
        Set<UUID> ids = new LinkedHashSet<>(req.deliveryIds());
        List<FuelDelivery> list = deliveries.findAllByIds(tenantId, ids);
        if (list.size() != ids.size()) throw new ResourceNotFoundException("Delivery", "one or more of the chosen deliveries");
        UUID customerId = list.get(0).getCustomerId();
        for (FuelDelivery d : list) {
            if (!"DELIVERED".equals(d.getStatus())) throw new IllegalStateException("Only completed deliveries can be invoiced.");
            if (d.getCustomerId() == null) throw new IllegalArgumentException("Delivery " + d.getReceiptNumber() + " has no customer, so it cannot be invoiced. Walk-in sales are billed at the point of sale.");
            if (!d.getCustomerId().equals(customerId)) throw new IllegalArgumentException("Choose deliveries for one customer at a time.");
        }
        tx.requireNoUnlinkedInvoice(tenantId, ids);
        tx.claim(tenantId, ids);
        // The trail is best effort: if it cannot be written the invoice still goes ahead, because the delivery state already tells the story.
        UUID attemptId = startAttemptQuietly(tenantId, customerId, ids, by);

        DraftInvoiceResult result;
        try {
            LocalDate today = LocalDate.now(SAST);
            var vat = invoicing.vatTreatment(tenantId, today);
            BigDecimal vatRate = vat.registered() && vat.ratePercent() != null ? vat.ratePercent() : BigDecimal.ZERO;
            int terms = accounts.findByCrmCustomerId(tenantId, customerId).map(FuelCustomerAccount::getPaymentTermsDays).orElse(30);
            list.sort(Comparator.comparing(FuelDelivery::getDeliveredAt));
            List<DraftInvoiceLine> lines = new ArrayList<>();
            StringBuilder notes = new StringBuilder("Fuel deliveries: ");
            for (FuelDelivery d : list) {
                // Audit P0-2: VAT per product. Petrol/diesel and marked paraffin are zero-rated; the label says why.
                lines.add(new DraftInvoiceLine(
                        "Fuel delivery " + d.getReceiptNumber() + " - " + FuelVatRules.productLabel(d.getFuelType()) + " - " + DAY.format(d.getDeliveredAt().atZone(SAST)),
                        "L", d.getLitresDelivered(), d.getPricePerLitre(), FuelVatRules.rateFor(d.getFuelType(), vatRate)));
                notes.append(d.getReceiptNumber()).append(' ');
            }
            String customerName = crm.findCustomerById(tenantId, customerId).map(CustomerSummary::name).orElse("customer");
            result = invoicing.createDraftInvoice(tenantId,
                    new DraftInvoice(customerId, "Fuel supply - " + customerName, notes.toString().trim(), today.plusDays(terms), lines));
        } catch (RuntimeException e) {
            String why = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            log.warn("Fuel invoicing failed for customer={} deliveries={}: {}", customerId, ids, why);
            tx.fail(tenantId, ids, why);
            recordQuietly(attemptId, () -> tx.attemptFailed(tenantId, attemptId, why));
            throw new IllegalStateException("The invoice could not be created: " + why + " The deliveries stay in the queue.");
        }
        final DraftInvoiceResult created = result;
        try {
            tx.link(tenantId, ids, result.id(), result.invoiceNumber());
            recordQuietly(attemptId, () -> tx.attemptCreated(tenantId, attemptId, created.id(), created.invoiceNumber()));
        } catch (RuntimeException e) {
            recordQuietly(attemptId, () -> tx.attemptLinkFailed(tenantId, attemptId, created.id(), created.invoiceNumber(), e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()));
            // The invoice exists; the claim will go stale and show up again. Say so rather than hide it.
            log.error("Invoice {} was created but could not be linked to deliveries {}", result.invoiceNumber(), ids, e);
            throw new IllegalStateException("Invoice " + result.invoiceNumber() + " was created in Invoicing but could not be linked here. Do not invoice these deliveries again; it is on the Needs attention list to finish.");
        }
        return new InvoiceCreatedResponse(result.id(), result.invoiceNumber(), result.subtotal(), result.vatTotal(), result.total(), ids.size());
    }

    private UUID startAttemptQuietly(TenantId tenantId, UUID customerId, Set<UUID> ids, UUID by) {
        try {
            return tx.startAttempt(tenantId, customerId, ids, by);
        } catch (RuntimeException e) {
            log.error("Could not record the invoice attempt for deliveries {}: {}", ids, e.getMessage());
            return null;
        }
    }

    private void recordQuietly(UUID attemptId, Runnable step) {
        if (attemptId == null) return;
        try {
            step.run();
        } catch (RuntimeException e) {
            log.error("Could not update the invoice attempt record: {}", e.getMessage());
        }
    }

    // ── One page at a time ──────────────────────────────────────────────────────

    /** {@link #queue}, one page at a time. */
    @Transactional(readOnly = true)
    public ListPage<InvoiceQueueLine> queuePage(TenantId tenantId, ListRequest ask) {
        return pages.page(ListQuery.of("fuel_deliveries", tenantId).and("r.status = 'DELIVERED' AND r.invoice_state IN ('NONE','FAILED') AND r.deleted_at IS NULL").search("r.receipt_number")
                        // A delivery without a time comes last, as before.
                        .by("deliveredAt", ListQuery.Key.time("COALESCE(r.delivered_at, 'infinity'::timestamp)")),
                ask, FuelDelivery.class, FuelDelivery::getId, found -> queueLines(tenantId, found));
    }
}
