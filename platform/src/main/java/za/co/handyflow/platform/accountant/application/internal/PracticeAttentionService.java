package za.co.handyflow.platform.accountant.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.accountant.dto.PracticeServiceDtos.*;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * One read-only screen of what needs attention: late documents, FICA gaps, deadlines at risk,
 * overloaded staff, old unbilled work, low realisation and recurring fees waiting to be billed.
 * Everything is filtered to the clients the caller may see.
 */
@Service
@RequiredArgsConstructor
public class PracticeAttentionService {

    private static final int MAX_ROWS = 50;

    private final JdbcTemplate jdbc;
    private final ClientAccessService access;
    private final PracticeWorkloadService workload;
    private final ClientRiskService risk;

    @Transactional(readOnly = true)
    public AttentionReport report(TenantId tenantId, LocalDate today) {
        UUID t = tenantId.getValue();

        List<LateDocumentClient> late = lateDocuments(tenantId, today);
        List<FicaGap> fica = ficaGaps(tenantId, today);
        Set<UUID> docsOverdue = new HashSet<>();
        late.forEach(l -> { if (l.openOverdue() > 0) docsOverdue.add(l.clientId()); });
        Set<UUID> ficaOpen = new HashSet<>();
        fica.forEach(f -> { if (!f.ficaCompleted()) ficaOpen.add(f.clientId()); });

        List<StaffLoad> staff = new ArrayList<>();
        for (WorkloadRow r : workload.workload(tenantId, today)) {
            List<String> why = PracticeAttentionRules.overloadReasons(r);
            if (!why.isEmpty()) staff.add(new StaffLoad(r.userId(), r.name(), why, r));
        }

        WipReport wip = workload.wip(tenantId, today);
        List<WipRow> old = wip.rows().stream()
                .filter(w -> w.days61to90().add(w.over90()).signum() > 0)
                .sorted(Comparator.comparing((WipRow w) -> w.days61to90().add(w.over90())).reversed())
                .limit(MAX_ROWS).toList();

        LocalDate from = today.minusDays(90);
        List<LowRealisationClient> low = new ArrayList<>();
        for (ProfitRow p : workload.profitability(tenantId, from, today).rows())
            if (PracticeAttentionRules.lowRealisation(p.realisationPercent(), p.standardValue()))
                low.add(new LowRealisationClient(p.clientId(), p.clientName(), p.standardValue(), p.billed(), p.realisationPercent()));
        low.sort(Comparator.comparing(LowRealisationClient::standardValue).reversed());

        return new AttentionReport(today, from, today, late, fica, deadlines(tenantId, today, docsOverdue, ficaOpen), staff,
                old, old.stream().map(w -> w.days61to90().add(w.over90())).reduce(BigDecimal.ZERO, BigDecimal::add),
                low.stream().limit(MAX_ROWS).toList(), recurring(tenantId, today), riskReview(tenantId, today));
    }

    /** Clients whose suggested risk rating is higher than the one staff set, worst first. */
    private List<RiskReview> riskReview(TenantId tenantId, LocalDate today) {
        return risk.all(tenantId, today).stream().filter(ClientRiskService.Assessment::worthReview)
                .sorted(Comparator.comparingInt(ClientRiskService.Assessment::score).reversed())
                .limit(MAX_ROWS)
                .map(a -> new RiskReview(a.clientId(), a.clientName(), a.currentRating(), a.suggestedRating(), a.score(),
                        a.factors().stream().map(ClientRiskRules.Factor::text).toList()))
                .toList();
    }

    private List<LateDocumentClient> lateDocuments(TenantId tenantId, LocalDate today) {
        List<LateDocumentClient> rows = new ArrayList<>();
        jdbc.query("""
                SELECT r.client_id, c.trading_name,
                       COUNT(*) FILTER (WHERE r.status IN ('PENDING', 'PARTIAL') AND r.due_date < ?),
                       MIN(r.due_date) FILTER (WHERE r.status IN ('PENDING', 'PARTIAL') AND r.due_date < ?),
                       COUNT(*) FILTER (WHERE r.status = 'COMPLETE' AND r.due_date IS NOT NULL AND r.completed_at >= ?),
                       COUNT(*) FILTER (WHERE r.status = 'COMPLETE' AND r.due_date IS NOT NULL AND r.completed_at >= ?
                                          AND r.completed_at::date > r.due_date)
                  FROM acc_document_requests r JOIN acc_clients c ON c.id = r.client_id
                 WHERE r.tenant_id = ? AND c.active AND c.deleted_at IS NULL
                 GROUP BY r.client_id, c.trading_name""", rs -> {
            int open = rs.getInt(3), done = rs.getInt(5), lateDone = rs.getInt(6);
            BigDecimal rate = PracticeAttentionRules.lateRatePercent(lateDone, done);
            if (open == 0 && (rate == null || lateDone < 2)) return;   // a single slip is not a pattern
            Date oldest = rs.getDate(4);
            rows.add(new LateDocumentClient(rs.getObject(1, UUID.class), rs.getString(2), open,
                    oldest == null ? null : oldest.toLocalDate(), done, lateDone, rate));
        }, Date.valueOf(today), Date.valueOf(today), java.sql.Timestamp.from(today.minusMonths(12).atStartOfDay(java.time.ZoneOffset.UTC).toInstant()),
                java.sql.Timestamp.from(today.minusMonths(12).atStartOfDay(java.time.ZoneOffset.UTC).toInstant()), tenantId.getValue());
        rows.sort(Comparator.comparingInt(LateDocumentClient::openOverdue).reversed()
                .thenComparing(l -> l.lateRatePercent() == null ? BigDecimal.ZERO : l.lateRatePercent(), Comparator.reverseOrder()));
        return access.visible(tenantId, rows, LateDocumentClient::clientId).stream().limit(MAX_ROWS).toList();
    }

    private List<FicaGap> ficaGaps(TenantId tenantId, LocalDate today) {
        List<FicaGap> rows = new ArrayList<>();
        jdbc.query("""
                SELECT c.id, c.trading_name, c.fica_completed,
                       COUNT(d.id) FILTER (WHERE d.expiry_date < ?),
                       COUNT(d.id) FILTER (WHERE NOT d.verified)
                  FROM acc_clients c LEFT JOIN acc_fica_documents d ON d.client_id = c.id
                 WHERE c.tenant_id = ? AND c.active AND c.deleted_at IS NULL
                 GROUP BY c.id, c.trading_name, c.fica_completed
                HAVING NOT c.fica_completed OR COUNT(d.id) FILTER (WHERE d.expiry_date < ?) > 0""", rs -> {
            rows.add(new FicaGap(rs.getObject(1, UUID.class), rs.getString(2), rs.getBoolean(3), rs.getInt(4), rs.getInt(5)));
        }, Date.valueOf(today), tenantId.getValue(), Date.valueOf(today));
        rows.sort(Comparator.comparingInt(FicaGap::documentsExpired).reversed().thenComparing(FicaGap::clientName));
        return access.visible(tenantId, rows, FicaGap::clientId).stream().limit(MAX_ROWS).toList();
    }

    private List<DeadlineRisk> deadlines(TenantId tenantId, LocalDate today, Set<UUID> docsOverdue, Set<UUID> ficaOpen) {
        List<DeadlineRisk> rows = new ArrayList<>();
        jdbc.query("""
                SELECT d.client_id, c.trading_name, d.deadline_type, d.adjusted_due_date
                  FROM acc_tax_deadlines d JOIN acc_clients c ON c.id = d.client_id
                 WHERE d.tenant_id = ? AND d.status IN ('PENDING', 'OVERDUE') AND c.active AND c.deleted_at IS NULL
                   AND d.adjusted_due_date <= ?""", rs -> {
            UUID id = rs.getObject(1, UUID.class);
            LocalDate due = rs.getDate(4).toLocalDate();
            long days = ChronoUnit.DAYS.between(today, due);
            boolean docs = docsOverdue.contains(id), fic = ficaOpen.contains(id);
            String risk = PracticeAttentionRules.deadlineRisk(days, docs, fic);
            if (risk != null) rows.add(new DeadlineRisk(id, rs.getString(2), rs.getString(3), due, days, risk, docs, fic));
        }, tenantId.getValue(), Date.valueOf(today.plusDays(PracticeAttentionRules.DEADLINE_WINDOW_DAYS)));
        List<String> order = List.of("CRITICAL", "HIGH", "WATCH");
        rows.sort(Comparator.comparingInt((DeadlineRisk r) -> order.indexOf(r.risk())).thenComparing(DeadlineRisk::dueDate));
        return access.visible(tenantId, rows, DeadlineRisk::clientId).stream().limit(MAX_ROWS).toList();
    }

    /** Recurring fees waiting to be billed, from the schedules' fee amount. Fees are shown as set on the schedule, without VAT added. */
    private RecurringOutlook recurring(TenantId tenantId, LocalDate today) {
        record Run(UUID clientId, LocalDate date, BigDecimal fee) {}
        List<Run> runs = new ArrayList<>();
        jdbc.query("""
                SELECT r.client_id, r.run_date, COALESCE(s.fee_amount, 0)
                  FROM acc_service_runs r JOIN acc_service_schedules s ON s.id = r.schedule_id
                 WHERE r.tenant_id = ? AND r.status = 'DUE' AND s.status = 'ACTIVE' AND r.run_date <= ?""", rs -> {
            runs.add(new Run(rs.getObject(1, UUID.class), rs.getDate(2).toLocalDate(), rs.getBigDecimal(3)));
        }, tenantId.getValue(), Date.valueOf(today.plusDays(30)));
        List<Run> seen = access.visible(tenantId, runs, Run::clientId);
        BigDecimal now = BigDecimal.ZERO, next = BigDecimal.ZERO;
        int nowN = 0, nextN = 0;
        for (Run r : seen) {
            if (!r.date().isAfter(today)) { now = now.add(r.fee()); nowN++; }
            else { next = next.add(r.fee()); nextN++; }
        }
        return new RecurringOutlook(now, nowN, next, nextN, true);
    }
}
