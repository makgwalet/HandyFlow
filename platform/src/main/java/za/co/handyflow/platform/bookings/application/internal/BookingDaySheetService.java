package za.co.handyflow.platform.bookings.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.bookings.domain.model.BookingDocumentModel;
import za.co.handyflow.platform.bookings.domain.model.BookingStaff;
import za.co.handyflow.platform.bookings.domain.repository.BookingStaffRepository;
import za.co.handyflow.platform.identity.TenantDetails;
import za.co.handyflow.platform.identity.TenantFacade;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.document.HtmlPdfDocumentRenderer;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The printable diary for one day: every live booking (cancelled ones left out), for everyone or one staff member, in time order. */
@Service
@RequiredArgsConstructor
public class BookingDaySheetService {

    private final JdbcTemplate jdbc;
    private final BookingStaffRepository staffRepo;
    private final TenantFacade tenantFacade;
    private final HtmlPdfDocumentRenderer renderer;
    private final BookingConfirmationPdfService confirmation;
    private final BookingClock clock;

    @Transactional(readOnly = true)
    public byte[] pdf(TenantId tenantId, LocalDate date, UUID staffId) {
        String scope = "All staff";
        if (staffId != null) {
            scope = staffRepo.findByTenantAndId(tenantId, staffId).map(BookingStaff::getName)
                    .orElseThrow(() -> new ResourceNotFoundException("BookingStaff", staffId.toString()));
        }
        String sql = """
                SELECT b.start_time, b.end_time, b.client_name, b.client_phone, s.name AS service, st.name AS staff, b.status, b.notes, br.name AS room
                FROM bookings b
                LEFT JOIN booking_services s  ON s.id  = b.service_id AND s.tenant_id  = b.tenant_id
                LEFT JOIN booking_staff    st ON st.id = b.staff_id   AND st.tenant_id = b.tenant_id
                LEFT JOIN booking_rooms    br ON br.id = b.room_id    AND br.tenant_id = b.tenant_id
                WHERE b.tenant_id = ? AND b.booking_date = ? AND b.status NOT IN ('CANCELLED')
                """ + (staffId != null ? " AND b.staff_id = ?" : "") + " ORDER BY b.start_time, st.name NULLS LAST, b.client_name LIMIT 500";
        Object[] args = staffId != null ? new Object[]{tenantId.getValue(), date, staffId} : new Object[]{tenantId.getValue(), date};
        List<BookingDocumentModel.SheetFacts> facts = jdbc.query(sql, (rs, i) -> new BookingDocumentModel.SheetFacts(
                rs.getObject("start_time", LocalTime.class), rs.getObject("end_time", LocalTime.class), rs.getString("client_name"), rs.getString("client_phone"),
                rs.getString("service"), rs.getString("staff"), rs.getString("status"), rs.getString("notes"), rs.getString("room")), args);

        TenantDetails t = tenantFacade.findTenantDetails(tenantId).orElse(null);
        var doc = BookingDocumentModel.daySheet(BookingConfirmationPdfService.business(t), date, scope, facts, LocalDateTime.now(clock.zone()));
        return renderer.pdf("bookings-day-sheet", Map.of("doc", doc, "brand", confirmation.branding(tenantId, t)));
    }
}
