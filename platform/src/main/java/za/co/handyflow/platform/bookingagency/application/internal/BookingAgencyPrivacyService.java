package za.co.handyflow.platform.bookingagency.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.bookingagency.domain.model.BookAgencyClient;
import za.co.handyflow.platform.bookingagency.domain.model.PrivacyRules;
import za.co.handyflow.platform.bookingagency.domain.repository.BookAgencyClientRepository;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * What the agency owes each client as its operator under POPIA: a record of the signed operator agreement, a copy of the client's
 * customer data on request, and removal of that data when the client leaves. Invoices and payments are kept: they hold no end-customer
 * details and the law requires financial records to be kept.
 */
@Service
@RequiredArgsConstructor
public class BookingAgencyPrivacyService {

    public record Privacy(LocalDate operatorAgreementOn, String operatorAgreementRef, Instant lastExportAt, Instant customerDataRemovedAt,
                          long bookings, long customers) {}

    private final JdbcTemplate jdbc;
    private final BookAgencyClientRepository clientRepo;
    private final AccessLogService accessLog;

    private BookAgencyClient client(TenantId tenantId, UUID clientId) {
        return clientRepo.findActiveById(tenantId.getValue(), clientId)
                .orElseThrow(() -> new ResourceNotFoundException("BookAgencyClient", clientId.toString()));
    }

    @Transactional(readOnly = true)
    public Privacy get(TenantId tenantId, UUID clientId) {
        client(tenantId, clientId);
        long[] counts = jdbc.query("SELECT count(*), count(DISTINCT lower(coalesce(customer_phone, customer_name))) FROM booka_bookings WHERE tenant_id = ? AND client_id = ?",
                rs -> rs.next() ? new long[]{rs.getLong(1), rs.getLong(2)} : new long[]{0, 0}, tenantId.getValue(), clientId);
        return jdbc.query("SELECT operator_agreement_on, operator_agreement_ref, last_export_at, customer_data_removed_at FROM booka_client_privacy WHERE client_id = ? AND tenant_id = ?",
                rs -> rs.next()
                        ? new Privacy(rs.getObject("operator_agreement_on", LocalDate.class), rs.getString("operator_agreement_ref"),
                                rs.getTimestamp("last_export_at") == null ? null : rs.getTimestamp("last_export_at").toInstant(),
                                rs.getTimestamp("customer_data_removed_at") == null ? null : rs.getTimestamp("customer_data_removed_at").toInstant(), counts[0], counts[1])
                        : new Privacy(null, null, null, null, counts[0], counts[1]),
                clientId, tenantId.getValue());
    }

    @Transactional
    public Privacy setAgreement(TenantId tenantId, UUID clientId, LocalDate signedOn, String reference) {
        client(tenantId, clientId);
        if (signedOn != null && signedOn.isAfter(LocalDate.now(java.time.ZoneId.of("Africa/Johannesburg")))) {
            throw new HandyFlowException("The agreement date cannot be in the future.", HttpStatus.UNPROCESSABLE_ENTITY, "AGREEMENT_DATE_FUTURE");
        }
        jdbc.update("""
                INSERT INTO booka_client_privacy (client_id, tenant_id, operator_agreement_on, operator_agreement_ref) VALUES (?,?,?,?)
                ON CONFLICT (client_id) DO UPDATE SET operator_agreement_on = EXCLUDED.operator_agreement_on,
                    operator_agreement_ref = EXCLUDED.operator_agreement_ref, updated_at = now()
                """, clientId, tenantId.getValue(), signedOn, reference == null || reference.isBlank() ? null : reference.trim());
        return get(tenantId, clientId);
    }

    /** Everything the agency holds about this client's customers, as one document the client can be given. */
    @Transactional
    public Map<String, Object> export(TenantId tenantId, UUID clientId) {
        BookAgencyClient c = client(tenantId, clientId);
        List<Map<String, Object>> bookings = jdbc.queryForList("""
                SELECT b.booking_number AS "bookingNumber", b.customer_name AS "customerName", b.customer_phone AS "customerPhone",
                       b.customer_email AS "customerEmail", b.start_datetime AS "start", b.end_datetime AS "end", b.status,
                       o.name AS "service", r.name AS "with", b.notes, b.cancel_reason AS "cancelReason", b.created_at AS "createdAt"
                FROM booka_bookings b JOIN booka_offerings o ON o.id = b.offering_id JOIN booka_resources r ON r.id = b.resource_id
                WHERE b.tenant_id = ? AND b.client_id = ? ORDER BY b.start_datetime
                """, tenantId.getValue(), clientId);
        List<Map<String, Object>> messages = jdbc.queryForList("""
                SELECT caller_name AS "callerName", caller_phone AS "callerPhone", caller_email AS "callerEmail", body AS "message", urgency, status,
                       taken_by_name AS "takenBy", taken_at AS "takenAt", read_at AS "readAt", read_by AS "readBy"
                FROM booka_messages WHERE tenant_id = ? AND client_id = ? ORDER BY taken_at
                """, tenantId.getValue(), clientId);
        List<Map<String, Object>> interactions = jdbc.queryForList("""
                SELECT channel, direction, outcome, caller_name AS "callerName", caller_phone AS "callerPhone", started_at AS "startedAt",
                       duration_seconds AS "durationSeconds", notes, agent_name AS "agent"
                FROM booka_interactions WHERE tenant_id = ? AND client_id = ? ORDER BY started_at
                """, tenantId.getValue(), clientId);
        List<AccessLogService.Entry> log = accessLog.recent(tenantId, clientId, 200, 0);
        jdbc.update("""
                INSERT INTO booka_client_privacy (client_id, tenant_id, last_export_at) VALUES (?,?, now())
                ON CONFLICT (client_id) DO UPDATE SET last_export_at = now(), updated_at = now()
                """, clientId, tenantId.getValue());
        accessLog.did(tenantId, clientId, null, AccessLogService.EXPORT, bookings.size() + " bookings, " + messages.size() + " messages and " + interactions.size() + " interactions exported");

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("client", c.getTradingName());
        out.put("exportedAt", Instant.now().toString());
        out.put("exportedBy", TenantContext.getCurrentUserName());
        out.put("bookings", bookings);
        out.put("messages", messages);
        out.put("interactions", interactions);
        out.put("whoLookedAtThisData", log);
        return out;
    }

    /** Removes customer names, phone numbers, email addresses and notes from every booking of a client that has left. Bookings stay as numbers and times. */
    @Transactional
    public int removeCustomerData(TenantId tenantId, UUID clientId, String typedName) {
        BookAgencyClient c = client(tenantId, clientId);
        String problem = PrivacyRules.removeProblem(c.getStatus(), typedName, c.getTradingName());
        if (problem != null) throw new HandyFlowException(PrivacyRules.message(problem), HttpStatus.UNPROCESSABLE_ENTITY, problem);
        int n = jdbc.update("""
                UPDATE booka_bookings SET customer_name = ?, customer_phone = NULL, customer_email = NULL, notes = NULL, cancel_reason = NULL, manage_token = NULL, updated_at = now()
                WHERE tenant_id = ? AND client_id = ?
                """, PrivacyRules.REMOVED_NAME, tenantId.getValue(), clientId);
        int msgs = jdbc.update("""
                UPDATE booka_messages SET caller_name = ?, caller_phone = NULL, caller_email = NULL, body = '[removed]', anonymised_at = now()
                WHERE tenant_id = ? AND client_id = ?
                """, PrivacyRules.REMOVED_NAME, tenantId.getValue(), clientId);
        int logged = jdbc.update("""
                UPDATE booka_interactions SET caller_name = ?, caller_phone = NULL, notes = NULL, anonymised_at = now()
                WHERE tenant_id = ? AND client_id = ?
                """, PrivacyRules.REMOVED_NAME, tenantId.getValue(), clientId);
        jdbc.update("""
                INSERT INTO booka_client_privacy (client_id, tenant_id, customer_data_removed_at) VALUES (?,?, now())
                ON CONFLICT (client_id) DO UPDATE SET customer_data_removed_at = now(), updated_at = now()
                """, clientId, tenantId.getValue());
        accessLog.did(tenantId, clientId, null, AccessLogService.REMOVED, n + " bookings, " + msgs + " messages and " + logged + " logged contacts cleared of customer details");
        return n;
    }
}
