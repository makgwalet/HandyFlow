package za.co.handyflow.platform.bookings.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.bookings.domain.model.Booking;
import za.co.handyflow.platform.bookings.domain.model.BookingDocumentModel;
import za.co.handyflow.platform.bookings.domain.model.BookingService;
import za.co.handyflow.platform.bookings.domain.model.BookingStaff;
import za.co.handyflow.platform.bookings.domain.repository.BookingServiceRepository;
import za.co.handyflow.platform.bookings.domain.repository.BookingStaffRepository;
import za.co.handyflow.platform.identity.TenantDetails;
import za.co.handyflow.platform.identity.TenantFacade;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.document.DocumentBranding;
import za.co.handyflow.platform.shared.document.HtmlPdfDocumentRenderer;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * The booking confirmation PDF, on the platform's document engine (the same one as invoices): the business's own name, logo and colour,
 * its address and phone, never HandyFlow's. The bookings module no longer uses iText.
 * Called when a booking is confirmed (attached to the email) and for the re-download on the booking.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BookingConfirmationPdfService {

    private final BookingServiceRepository serviceRepo;
    private final BookingStaffRepository   staffRepo;
    private final TenantFacade             tenantFacade;
    private final HtmlPdfDocumentRenderer  renderer;
    private final BookingClock             clock;

    public byte[] generate(TenantId tenantId, Booking booking) {
        String serviceName = serviceRepo.findById(booking.getServiceId())
                .filter(s -> tenantId.getValue().equals(s.getTenantId())).map(BookingService::getName).orElse("Appointment");
        String staffName = booking.getStaffId() == null ? null
                : staffRepo.findByTenantAndId(tenantId, booking.getStaffId()).map(BookingStaff::getName).orElse(null);
        TenantDetails t = tenantFacade.findTenantDetails(tenantId).orElse(null);

        var doc = BookingDocumentModel.confirmation(business(t),
                new BookingDocumentModel.ConfirmationFacts(booking.getStatus(), booking.getBookingNumber(), booking.getClientName(), serviceName, staffName,
                        booking.getBookingDate(), booking.getStartTime(), booking.getEndTime(), booking.getPrice(), booking.getNotes()),
                LocalDateTime.now(clock.zone()));
        byte[] pdf = renderer.pdf("bookings-confirmation", Map.of("doc", doc, "brand", branding(tenantId, t)));
        log.info("[Bookings] Confirmation PDF generated booking={} size={}B", booking.getBookingNumber(), pdf.length);
        return pdf;
    }

    static BookingDocumentModel.Business business(TenantDetails t) {
        if (t == null) return BookingDocumentModel.Business.of(null, null, null, null);
        return BookingDocumentModel.Business.of(t.companyName(), BookingMailer.addressLine(t.address()), t.phone(), t.email());
    }

    DocumentBranding branding(TenantId tenantId, TenantDetails t) {
        String color = tenantFacade.findBrandColor(tenantId).orElse(null);
        return DocumentBranding.of(t == null ? null : t.companyName(), color, t == null ? null : t.logoUrl(), null, false);
    }
}
