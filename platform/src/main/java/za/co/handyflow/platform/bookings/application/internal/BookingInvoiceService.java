package za.co.handyflow.platform.bookings.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.bookings.domain.model.Booking;
import za.co.handyflow.platform.bookings.domain.model.BookingInvoiceRules;
import za.co.handyflow.platform.bookings.domain.model.BookingService;
import za.co.handyflow.platform.bookings.domain.model.BookingStaff;
import za.co.handyflow.platform.bookings.domain.repository.BookingRepository;
import za.co.handyflow.platform.bookings.domain.repository.BookingServiceRepository;
import za.co.handyflow.platform.bookings.domain.repository.BookingStaffRepository;
import za.co.handyflow.platform.bookings.dto.MoneyDtos.*;
import za.co.handyflow.platform.crm.CrmFacade;
import za.co.handyflow.platform.crm.CustomerGate;
import za.co.handyflow.platform.invoicing.application.InvoicingFacade;
import za.co.handyflow.platform.invoicing.application.InvoicingFacade.DraftInvoice;
import za.co.handyflow.platform.invoicing.application.InvoicingFacade.DraftInvoiceLine;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Turns a finished booking into a DRAFT invoice in Invoicing (never issued here: a person reviews and issues it), links the invoice to the
 * booking, and links a booking to a customer. VAT follows the company's own VAT setting; whether service prices already include VAT is a
 * Bookings setting (default yes).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BookingInvoiceService {

    private final BookingRepository bookingRepo;
    private final BookingServiceRepository serviceRepo;
    private final BookingStaffRepository staffRepo;
    private final InvoicingFacade invoicing;
    private final CrmFacade crmFacade;
    private final JdbcTemplate jdbc;
    private final BookingClock clock;

    @Transactional
    public InvoiceResponse invoice(TenantId tenantId, UUID bookingId, BigDecimal noShowFee) {
        Booking b = bookingRepo.findByTenantAndIdForUpdate(tenantId, bookingId).orElseThrow(() -> new ResourceNotFoundException("Booking", bookingId.toString()));
        var refusal = BookingInvoiceRules.check(b.getStatus(), b.getCustomerId() != null, b.getPrice(), noShowFee, b.getInvoiceId() != null);
        if (refusal.isPresent()) throw new HandyFlowException(refusal.get().message(), HttpStatus.CONFLICT, refusal.get().code());

        boolean noShow = "NO_SHOW".equals(b.getStatus());
        BigDecimal amount = noShow ? noShowFee : b.getPrice();
        var vat = invoicing.vatTreatment(tenantId, clock.now().toLocalDate());
        BigDecimal rate = vat != null && vat.registered() && vat.ratePercent() != null ? vat.ratePercent() : BigDecimal.ZERO;
        BigDecimal net = BookingInvoiceRules.netPrice(amount, pricesIncludeVat(tenantId), rate);

        String service = serviceRepo.findById(b.getServiceId()).filter(s -> tenantId.getValue().equals(s.getTenantId())).map(BookingService::getName).orElse(null);
        String staff = b.getStaffId() == null ? null : staffRepo.findByTenantAndId(tenantId, b.getStaffId()).map(BookingStaff::getName).orElse(null);
        String line = BookingInvoiceRules.lineDescription(service, staff, b.getBookingDate(), b.getStartTime(), b.getBookingNumber(), noShow);

        InvoicingFacade.DraftInvoiceResult made;
        try {
            made = invoicing.createDraftInvoice(tenantId, new DraftInvoice(b.getCustomerId(), "Booking " + b.getBookingNumber(),
                    "Booking " + b.getBookingNumber(), null, List.of(new DraftInvoiceLine(line, "each", BigDecimal.ONE, net, rate))));
        } catch (IllegalArgumentException e) {
            throw new HandyFlowException("The invoice could not be created: " + e.getMessage(), HttpStatus.UNPROCESSABLE_ENTITY, "INVOICE_NOT_CREATED");
        }
        b.linkInvoice(made.id());
        bookingRepo.save(b);
        log.info("[Bookings] Booking {} invoiced as draft {} (noShowFee={}) tenant={}", b.getBookingNumber(), made.invoiceNumber(), noShow, tenantId);
        return new InvoiceResponse(made.id(), made.invoiceNumber(), made.subtotal(), made.vatTotal(), made.total());
    }

    /** Links a booking to a customer, so it can be invoiced. A blocked or unknown customer is refused. */
    @Transactional
    public void linkCustomer(TenantId tenantId, UUID bookingId, UUID customerId) {
        Booking b = bookingRepo.findByTenantAndId(tenantId, bookingId).orElseThrow(() -> new ResourceNotFoundException("Booking", bookingId.toString()));
        if (!crmFacade.customerExists(tenantId, customerId)) throw new ResourceNotFoundException("Customer", customerId.toString());
        CustomerGate.requireNotBlocked(crmFacade, tenantId, customerId);
        b.linkCustomer(customerId);
        bookingRepo.save(b);
        try { crmFacade.notifyBookingLinked(tenantId, customerId, b.getId(), null); }
        catch (RuntimeException e) { log.warn("Could not record booking={} on the customer timeline: {}", b.getBookingNumber(), e.getMessage()); }
    }

    @Transactional(readOnly = true)
    public MoneySettings settings(TenantId tenantId) {
        return new MoneySettings(pricesIncludeVat(tenantId));
    }

    @Transactional
    public MoneySettings saveSettings(TenantId tenantId, MoneySettings s) {
        jdbc.update("""
                INSERT INTO booking_money_settings (tenant_id, prices_include_vat, updated_at) VALUES (?, ?, now())
                ON CONFLICT (tenant_id) DO UPDATE SET prices_include_vat = EXCLUDED.prices_include_vat, updated_at = now()""", tenantId.getValue(), s.pricesIncludeVat());
        return s;
    }

    private boolean pricesIncludeVat(TenantId tenantId) {
        List<Boolean> r = jdbc.query("SELECT prices_include_vat FROM booking_money_settings WHERE tenant_id = ?", (rs, i) -> rs.getBoolean(1), tenantId.getValue());
        return r.isEmpty() || r.get(0);
    }
}
