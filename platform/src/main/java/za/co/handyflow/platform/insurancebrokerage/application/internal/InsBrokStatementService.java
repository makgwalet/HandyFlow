package za.co.handyflow.platform.insurancebrokerage.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.insurancebrokerage.domain.rules.InsBrokRules;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Insurer commission statements, typed in by hand or read from a CSV file and matched to expected commission by a person. The system only suggests a match
 * (by policy number); a person confirms it. Differences are shown, never corrected. Nothing here touches the ledger. A closed
 * statement is never changed.
 */
@Service
@RequiredArgsConstructor
public class InsBrokStatementService {

    private final JdbcTemplate jdbc;
    private final InsBrokInsurerService insurerService;
    private final InsBrokHistoryService history;
    private final InsBrokAccessService access;

    @Transactional(readOnly = true)
    public List<Map<String, Object>> list(TenantId tenantId, UUID insurerId) {
        access.requireUnrestricted(tenantId);
        String sql = "SELECT s.id, s.insurer_id AS \"insurerId\", i.name AS \"insurerName\", s.reference, s.statement_date AS \"statementDate\", "
                + "s.status, COUNT(l.id) AS \"lines\", COUNT(l.id) FILTER (WHERE l.expected_id IS NULL) AS \"unmatched\", "
                + "COALESCE(SUM(l.amount), 0) AS total "
                + "FROM insbrok_statements s JOIN insbrok_insurers i ON i.id = s.insurer_id AND i.tenant_id = s.tenant_id "
                + "LEFT JOIN insbrok_statement_lines l ON l.statement_id = s.id AND l.tenant_id = s.tenant_id WHERE s.tenant_id = ? "
                + (insurerId == null ? "" : "AND s.insurer_id = ? ")
                + "GROUP BY s.id, i.name ORDER BY s.statement_date DESC, s.created_at DESC LIMIT 200";
        return insurerId == null ? jdbc.queryForList(sql, tenantId.getValue()) : jdbc.queryForList(sql, tenantId.getValue(), insurerId);
    }

    @Transactional
    public UUID create(TenantId tenantId, UUID insurerId, String reference, LocalDate date, LocalDate from, LocalDate to, UUID userId) {
        access.requireUnrestricted(tenantId);
        InsBrokRules.requireStatement(reference, date, from, to);
        insurerService.findActive(tenantId, insurerId);
        UUID id = UUID.randomUUID();
        try {
            jdbc.update("INSERT INTO insbrok_statements (id, tenant_id, insurer_id, reference, statement_date, period_from, period_to, created_by) "
                    + "VALUES (?, ?, ?, ?, ?, ?, ?, ?)", id, tenantId.getValue(), insurerId, reference.trim(), Date.valueOf(date),
                    from == null ? null : Date.valueOf(from), to == null ? null : Date.valueOf(to), userId);
        } catch (org.springframework.dao.DuplicateKeyException e) {
            throw new IllegalArgumentException("This insurer already has a statement with that reference");
        }
        history.record(tenantId, "STATEMENT", id, "CREATED", "Statement " + reference.trim() + " added");
        return id;
    }

    /** The statement with its lines. Each unmatched line carries a suggested expected commission when there is one clear answer. */
    @Transactional(readOnly = true)
    public Map<String, Object> detail(TenantId tenantId, UUID id) {
        access.requireUnrestricted(tenantId);
        Map<String, Object> header = header(tenantId, id);
        UUID insurerId = (UUID) header.get("insurerId");
        List<Map<String, Object>> lines = jdbc.queryForList(
                "SELECT l.id, l.policy_number AS \"policyNumber\", l.description, l.amount, l.expected_id AS \"expectedId\", "
                        + "p.policy_number AS \"matchedPolicyNumber\" FROM insbrok_statement_lines l "
                        + "LEFT JOIN insbrok_expected_commissions e ON e.id = l.expected_id AND e.tenant_id = l.tenant_id "
                        + "LEFT JOIN insbrok_policies p ON p.id = e.policy_id AND p.tenant_id = e.tenant_id "
                        + "WHERE l.tenant_id = ? AND l.statement_id = ? ORDER BY l.created_at, l.id", tenantId.getValue(), id);
        List<InsBrokRules.MatchCandidate> candidates = candidates(tenantId, insurerId);
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> l : lines) {
            Map<String, Object> row = new HashMap<>(l);
            if (l.get("expectedId") == null) {
                row.put("suggestedExpectedId", InsBrokRules.suggestMatch((String) l.get("policyNumber"), (BigDecimal) l.get("amount"), candidates));
            }
            out.add(row);
        }
        header.put("lines", out);
        return header;
    }

    /** Expected commission that is still open for this insurer, with what is outstanding on each. */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> openExpected(TenantId tenantId, UUID insurerId) {
        access.requireUnrestricted(tenantId);
        return jdbc.queryForList("SELECT e.id, p.policy_number AS \"policyNumber\", e.amount, "
                + "e.amount - COALESCE((SELECT SUM(l.amount) FROM insbrok_statement_lines l WHERE l.tenant_id = e.tenant_id AND l.expected_id = e.id), 0) "
                + "- COALESCE((SELECT SUM(c.amount) FROM insbrok_clawbacks c WHERE c.tenant_id = e.tenant_id AND c.expected_id = e.id AND c.status = 'ACTIVE'), 0) AS outstanding "
                + "FROM insbrok_expected_commissions e JOIN insbrok_policies p ON p.id = e.policy_id AND p.tenant_id = e.tenant_id "
                + "WHERE e.tenant_id = ? AND e.insurer_id = ? AND e.status = 'EXPECTED' ORDER BY p.policy_number LIMIT 500",
                tenantId.getValue(), insurerId);
    }

    @Transactional
    public UUID addLine(TenantId tenantId, UUID statementId, String policyNumber, String description, BigDecimal amount) {
        access.requireUnrestricted(tenantId);
        InsBrokRules.requireStatementLine(policyNumber, description, amount);
        requireOpen(tenantId, statementId);
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO insbrok_statement_lines (id, tenant_id, statement_id, policy_number, description, amount) VALUES (?, ?, ?, ?, ?, ?)",
                id, tenantId.getValue(), statementId, blankToNull(policyNumber), blankToNull(description), amount);
        return id;
    }

    /**
     * Adds the lines read from an insurer's file to an open statement. Every line is checked first and nothing is added unless all are fine.
     * The lines come in unmatched; a person confirms each match afterwards. The history keeps the number of lines, not their content.
     */
    @Transactional
    public int addLines(TenantId tenantId, UUID statementId, List<String> policyNumbers, List<String> descriptions, List<BigDecimal> amounts) {
        access.requireUnrestricted(tenantId);
        InsBrokRules.requireStatementUpload(amounts, policyNumbers, descriptions);
        requireOpen(tenantId, statementId);
        for (int i = 0; i < amounts.size(); i++) {
            jdbc.update("INSERT INTO insbrok_statement_lines (id, tenant_id, statement_id, policy_number, description, amount) VALUES (?, ?, ?, ?, ?, ?)",
                    UUID.randomUUID(), tenantId.getValue(), statementId, blankToNull(policyNumbers.get(i)), blankToNull(descriptions.get(i)), amounts.get(i));
        }
        history.record(tenantId, "STATEMENT", statementId, "LINES_UPLOADED", amounts.size() + " lines added from a file");
        return amounts.size();
    }

    @Transactional
    public void deleteLine(TenantId tenantId, UUID statementId, UUID lineId) {
        access.requireUnrestricted(tenantId);
        requireOpen(tenantId, statementId);
        int n = jdbc.update("DELETE FROM insbrok_statement_lines WHERE tenant_id = ? AND statement_id = ? AND id = ?",
                tenantId.getValue(), statementId, lineId);
        if (n == 0) throw new ResourceNotFoundException("InsBrokStatementLine", lineId.toString());
    }

    /** A person confirms a match. The expected commission must be this insurer's and not void. */
    @Transactional
    public void match(TenantId tenantId, UUID statementId, UUID lineId, UUID expectedId, UUID userId) {
        access.requireUnrestricted(tenantId);
        UUID insurerId = requireOpen(tenantId, statementId);
        List<UUID> ok = jdbc.query("SELECT id FROM insbrok_expected_commissions WHERE tenant_id = ? AND id = ? AND insurer_id = ? AND status = 'EXPECTED'",
                (rs, n) -> rs.getObject(1, UUID.class), tenantId.getValue(), expectedId, insurerId);
        if (ok.isEmpty()) throw new IllegalArgumentException("That expected commission is not open for this insurer");
        int n = jdbc.update("UPDATE insbrok_statement_lines SET expected_id = ?, matched_by = ?, matched_at = now() "
                + "WHERE tenant_id = ? AND statement_id = ? AND id = ?", expectedId, userId, tenantId.getValue(), statementId, lineId);
        if (n == 0) throw new ResourceNotFoundException("InsBrokStatementLine", lineId.toString());
    }

    @Transactional
    public void unmatch(TenantId tenantId, UUID statementId, UUID lineId) {
        access.requireUnrestricted(tenantId);
        requireOpen(tenantId, statementId);
        int n = jdbc.update("UPDATE insbrok_statement_lines SET expected_id = NULL, matched_by = NULL, matched_at = NULL "
                + "WHERE tenant_id = ? AND statement_id = ? AND id = ?", tenantId.getValue(), statementId, lineId);
        if (n == 0) throw new ResourceNotFoundException("InsBrokStatementLine", lineId.toString());
    }

    /** Closing locks the statement. Lines left unmatched stay on record as unmatched. */
    @Transactional
    public void close(TenantId tenantId, UUID statementId) {
        access.requireUnrestricted(tenantId);
        requireOpen(tenantId, statementId);
        jdbc.update("UPDATE insbrok_statements SET status = 'CLOSED', closed_at = now() WHERE tenant_id = ? AND id = ?",
                tenantId.getValue(), statementId);
        history.record(tenantId, "STATEMENT", statementId, "CLOSED", "Statement closed");
    }

    private List<InsBrokRules.MatchCandidate> candidates(TenantId tenantId, UUID insurerId) {
        return jdbc.query("SELECT e.id, p.policy_number, "
                + "e.amount - COALESCE((SELECT SUM(l.amount) FROM insbrok_statement_lines l WHERE l.tenant_id = e.tenant_id AND l.expected_id = e.id), 0) "
                + "- COALESCE((SELECT SUM(c.amount) FROM insbrok_clawbacks c WHERE c.tenant_id = e.tenant_id AND c.expected_id = e.id AND c.status = 'ACTIVE'), 0) "
                + "FROM insbrok_expected_commissions e JOIN insbrok_policies p ON p.id = e.policy_id AND p.tenant_id = e.tenant_id "
                + "WHERE e.tenant_id = ? AND e.insurer_id = ? AND e.status = 'EXPECTED'",
                (rs, n) -> new InsBrokRules.MatchCandidate(rs.getObject(1, UUID.class), rs.getString(2), rs.getBigDecimal(3)),
                tenantId.getValue(), insurerId);
    }

    private Map<String, Object> header(TenantId tenantId, UUID id) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT s.id, s.insurer_id AS \"insurerId\", i.name AS \"insurerName\", s.reference, "
                + "s.statement_date AS \"statementDate\", s.period_from AS \"periodFrom\", s.period_to AS \"periodTo\", s.status "
                + "FROM insbrok_statements s JOIN insbrok_insurers i ON i.id = s.insurer_id AND i.tenant_id = s.tenant_id "
                + "WHERE s.tenant_id = ? AND s.id = ?", tenantId.getValue(), id);
        if (rows.isEmpty()) throw new ResourceNotFoundException("InsBrokStatement", id.toString());
        return new HashMap<>(rows.get(0));
    }

    /** Returns the insurer's id, or refuses when the statement is closed. */
    private UUID requireOpen(TenantId tenantId, UUID id) {
        Map<String, Object> h = header(tenantId, id);
        if (!"OPEN".equals(h.get("status"))) throw new IllegalStateException("This statement is closed and cannot be changed");
        return (UUID) h.get("insurerId");
    }

    private static String blankToNull(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
