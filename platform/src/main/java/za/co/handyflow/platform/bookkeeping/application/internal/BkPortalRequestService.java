package za.co.handyflow.platform.bookkeeping.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * What the practice has asked the client for (a missing document or a question), and the client's answer. The client is the
 * one their portal login is granted; nothing here takes a client id from the request.
 */
@Service
@RequiredArgsConstructor
public class BkPortalRequestService {

    private final JdbcTemplate jdbc;
    private final BkPortalDataService portalData;
    private final AuditTrailFacade trail;

    public record Request(UUID id, String kind, String question, String status, String answer, String documentRef, Instant askedAt,
                          Instant answeredAt, LocalDate lineDate, String lineDescription, BigDecimal lineAmount, String lineType) {}

    public record AnswerRequest(String answer, String documentRef) {}

    /** Open requests first, then answered ones still waiting for the practice; closed ones are not shown. */
    @Transactional(readOnly = true)
    public List<Request> mine(TenantId tenantId, UUID portalUserId) {
        UUID clientId = portalData.resolveClientId(tenantId, portalUserId);
        return jdbc.query("""
                SELECT q.id, q.kind, q.question, q.status, q.answer, q.document_ref, q.asked_at, q.answered_at,
                       t.transaction_date, t.description, t.amount, t.transaction_type
                  FROM bk_client_queries q LEFT JOIN bk_bank_transactions t ON t.id = q.transaction_id
                 WHERE q.tenant_id = ? AND q.client_id = ? AND q.status IN ('OPEN', 'ANSWERED')
                 ORDER BY CASE q.status WHEN 'OPEN' THEN 0 ELSE 1 END, q.asked_at DESC""",
                (rs, n) -> new Request(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5),
                        rs.getString(6), rs.getTimestamp(7).toInstant(), rs.getTimestamp(8) == null ? null : rs.getTimestamp(8).toInstant(),
                        rs.getDate(9) == null ? null : rs.getDate(9).toLocalDate(), rs.getString(10), rs.getBigDecimal(11), rs.getString(12)),
                tenantId.getValue(), clientId);
    }

    @Transactional
    public List<Request> answer(TenantId tenantId, UUID portalUserId, UUID queryId, AnswerRequest req) {
        UUID clientId = portalData.resolveClientId(tenantId, portalUserId);
        List<String> status = jdbc.queryForList("SELECT status FROM bk_client_queries WHERE id = ? AND tenant_id = ? AND client_id = ?",
                String.class, queryId, tenantId.getValue(), clientId);
        // Another client's request looks the same as one that does not exist.
        if (status.isEmpty()) throw new HandyFlowException("Request not found", HttpStatus.NOT_FOUND, "REQUEST_NOT_FOUND");
        String answer = req == null || req.answer() == null || req.answer().isBlank() ? null : req.answer().trim();
        String ref = req == null || req.documentRef() == null || req.documentRef().isBlank() ? null : req.documentRef().trim();
        Integer files = jdbc.queryForObject("SELECT count(*) FROM bk_client_query_files WHERE tenant_id = ? AND client_id = ? AND query_id = ?",
                Integer.class, tenantId.getValue(), clientId, queryId);
        String problem = BkWorkRules.answerProblem(status.get(0), answer, ref, files == null ? 0 : files);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, "REQUEST_NOT_OPEN");
        jdbc.update("""
                UPDATE bk_client_queries SET status = 'ANSWERED', answer = ?, document_ref = ?, answered_by = ?, answered_at = now()
                 WHERE id = ? AND tenant_id = ? AND client_id = ? AND status = 'OPEN'""", answer, ref, portalUserId, queryId, tenantId.getValue(), clientId);
        trail.record(tenantId, "BK_CLIENT_REQUEST_ANSWERED", "BK_CLIENT_QUERY", queryId, Map.of("status", "OPEN"),
                Map.of("status", "ANSWERED", "answeredBy", String.valueOf(portalUserId), "viaPortal", true));
        return mine(tenantId, portalUserId);
    }
}
