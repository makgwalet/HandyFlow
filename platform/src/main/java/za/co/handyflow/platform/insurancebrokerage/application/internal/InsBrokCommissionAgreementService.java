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
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * What each insurer has agreed to pay the brokerage. An agreement is never edited: to change a rate, end the old one and add a new one,
 * so the rate that applied to an earlier policy can still be seen. Nothing here touches the ledger.
 */
@Service
@RequiredArgsConstructor
public class InsBrokCommissionAgreementService {

    private final JdbcTemplate jdbc;
    private final InsBrokInsurerService insurerService;
    private final InsBrokHistoryService history;

    @Transactional(readOnly = true)
    public List<Map<String, Object>> list(TenantId tenantId, UUID insurerId) {
        String sql = "SELECT a.id, a.insurer_id AS \"insurerId\", i.name AS \"insurerName\", a.line_of_business AS \"lineOfBusiness\", "
                + "a.rate_pct AS \"ratePct\", a.effective_from AS \"effectiveFrom\", a.effective_to AS \"effectiveTo\", a.active, a.notes "
                + "FROM insbrok_commission_agreements a JOIN insbrok_insurers i ON i.id = a.insurer_id AND i.tenant_id = a.tenant_id "
                + "WHERE a.tenant_id = ? " + (insurerId == null ? "" : "AND a.insurer_id = ? ")
                + "ORDER BY i.name, a.line_of_business NULLS FIRST, a.effective_from DESC LIMIT 500";
        return insurerId == null ? jdbc.queryForList(sql, tenantId.getValue())
                : jdbc.queryForList(sql, tenantId.getValue(), insurerId);
    }

    @Transactional
    public UUID create(TenantId tenantId, UUID insurerId, String line, BigDecimal ratePct, LocalDate from, LocalDate to,
                       String notes, UUID userId) {
        InsBrokRules.requireAgreement(line, ratePct, from, to);
        insurerService.findActive(tenantId, insurerId);
        for (Map<String, Object> existing : list(tenantId, insurerId)) {
            if (!Boolean.TRUE.equals(existing.get("active"))) continue;
            if (!java.util.Objects.equals(line, existing.get("lineOfBusiness"))) continue;
            LocalDate f = toLocal(existing.get("effectiveFrom")), t = toLocal(existing.get("effectiveTo"));
            if (InsBrokRules.overlaps(from, to, f, t)) {
                throw new IllegalArgumentException("This insurer already has an agreement for the same cover that overlaps these dates. "
                        + "End the old one first.");
            }
        }
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO insbrok_commission_agreements (id, tenant_id, insurer_id, line_of_business, rate_pct, effective_from, "
                + "effective_to, notes, created_by) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)", id, tenantId.getValue(), insurerId, line,
                ratePct, Date.valueOf(from), to == null ? null : Date.valueOf(to),
                notes == null || notes.isBlank() ? null : notes.trim(), userId);
        history.record(tenantId, "AGREEMENT", id, "CREATED", "Agreement added: " + ratePct.stripTrailingZeros().toPlainString() + "% from " + from
                + (to == null ? "" : " to " + to) + (line == null ? ", all covers" : ", " + line));
        return id;
    }

    /** Ends an agreement on a date (it stays on record). It must not be ended before it started. */
    @Transactional
    public void end(TenantId tenantId, UUID id, LocalDate endDate) {
        List<LocalDate> from = jdbc.query("SELECT effective_from FROM insbrok_commission_agreements WHERE tenant_id = ? AND id = ?",
                (rs, n) -> rs.getDate(1).toLocalDate(), tenantId.getValue(), id);
        if (from.isEmpty()) throw new ResourceNotFoundException("InsBrokCommissionAgreement", id.toString());
        if (endDate == null || endDate.isBefore(from.get(0))) {
            throw new IllegalArgumentException("The end date cannot be before the start date");
        }
        jdbc.update("UPDATE insbrok_commission_agreements SET effective_to = ? WHERE tenant_id = ? AND id = ?",
                Date.valueOf(endDate), tenantId.getValue(), id);
        history.record(tenantId, "AGREEMENT", id, "ENDED", "Agreement ended on " + endDate);
    }

    /** The agreement rate in force for an insurer, cover and date, or null when none applies. */
    @Transactional(readOnly = true)
    public BigDecimal rateFor(TenantId tenantId, UUID insurerId, String line, LocalDate on) {
        List<InsBrokRules.AgreementRow> rows = jdbc.query(
                "SELECT line_of_business, effective_from, effective_to, rate_pct FROM insbrok_commission_agreements "
                        + "WHERE tenant_id = ? AND insurer_id = ? AND active = true",
                (rs, n) -> new InsBrokRules.AgreementRow(rs.getString(1), rs.getDate(2).toLocalDate(),
                        rs.getDate(3) == null ? null : rs.getDate(3).toLocalDate(), rs.getBigDecimal(4)),
                tenantId.getValue(), insurerId);
        return InsBrokRules.agreementRate(rows, line, on);
    }

    private static LocalDate toLocal(Object d) {
        return d == null ? null : d instanceof Date sql ? sql.toLocalDate() : LocalDate.parse(d.toString());
    }
}
