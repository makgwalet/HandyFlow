package za.co.handyflow.platform.auditpractice.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.auditpractice.application.internal.TrialBalanceRules.LeadRow;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.*;

/** Flux review: the lead schedule lines that moved more than the firm's thresholds, with the explanations given. Every query is limited to the firm. */
@Service
@RequiredArgsConstructor
public class FluxService {

    public record Settings(BigDecimal percentThreshold, BigDecimal amountThreshold) {}
    public record FluxRow(String caption, BigDecimal current, BigDecimal prior, BigDecimal change, BigDecimal changePercent, boolean flagged, String explanation, OffsetDateTime explainedAt, int versions) {}
    public record Flux(Settings settings, List<FluxRow> rows, int flaggedCount, int unexplained) {}
    public record Version(String explanation, OffsetDateTime at) {}
    public record ExplainBody(String caption, String text) {}

    private final JdbcTemplate jdbc;
    private final TrialBalanceService trialBalances;

    @Transactional(readOnly = true)
    public Flux flux(TenantId t, UUID engagementId) {
        List<LeadRow> lead = trialBalances.lead(t, engagementId).rows();
        Settings s = settings(t, engagementId);
        Map<String, List<Object[]>> by = new HashMap<>();
        for (Object[] e : jdbc.query("SELECT lower(caption), explanation, created_at FROM ap_flux_explanations WHERE tenant_id = ? AND engagement_id = ? ORDER BY created_at DESC, id DESC",
                (rs, i) -> new Object[]{rs.getString(1), rs.getString(2), rs.getObject(3, OffsetDateTime.class)}, t.getValue(), engagementId))
            by.computeIfAbsent((String) e[0], k -> new ArrayList<>()).add(e);
        List<FluxRow> rows = new ArrayList<>();
        int flagged = 0, unexplained = 0;
        for (LeadRow l : lead) {
            boolean f = FluxRules.flagged(l.change(), l.changePercent(), s.percentThreshold(), s.amountThreshold());
            List<Object[]> v = by.getOrDefault(l.caption().toLowerCase(), List.of());
            if (f) { flagged++; if (v.isEmpty()) unexplained++; }
            rows.add(new FluxRow(l.caption(), l.current(), l.prior(), l.change(), l.changePercent(), f, v.isEmpty() ? null : (String) v.get(0)[1], v.isEmpty() ? null : (OffsetDateTime) v.get(0)[2], v.size()));
        }
        return new Flux(s, rows, flagged, unexplained);
    }

    @Transactional(readOnly = true)
    public List<Version> history(TenantId t, UUID engagementId, String caption) {
        exists(t, engagementId);
        return jdbc.query("SELECT explanation, created_at FROM ap_flux_explanations WHERE tenant_id = ? AND engagement_id = ? AND lower(caption) = lower(?) ORDER BY created_at DESC, id DESC",
                (rs, i) -> new Version(rs.getString(1), rs.getObject(2, OffsetDateTime.class)), t.getValue(), engagementId, caption);
    }

    @Transactional
    public Flux setSettings(TenantId t, UUID engagementId, Settings b, UUID by) {
        bad(WorkpaperRules.openProblem(exists(t, engagementId)));
        bad(FluxRules.settingsProblem(b.percentThreshold(), b.amountThreshold()));
        jdbc.update("INSERT INTO ap_flux_settings (tenant_id, engagement_id, percent_threshold, amount_threshold, set_by) VALUES (?,?,?,?,?) "
                        + "ON CONFLICT (engagement_id) DO UPDATE SET percent_threshold = EXCLUDED.percent_threshold, amount_threshold = EXCLUDED.amount_threshold, set_by = EXCLUDED.set_by, updated_at = now() "
                        + "WHERE ap_flux_settings.tenant_id = EXCLUDED.tenant_id",
                t.getValue(), engagementId, b.percentThreshold(), b.amountThreshold(), by);
        return flux(t, engagementId);
    }

    @Transactional
    public Flux explain(TenantId t, UUID engagementId, ExplainBody b, UUID by) {
        bad(WorkpaperRules.openProblem(exists(t, engagementId)));
        bad(FluxRules.explanationProblem(b.text()));
        String caption = trialBalances.lead(t, engagementId).rows().stream().map(LeadRow::caption).filter(c -> c.equalsIgnoreCase(b.caption() == null ? "" : b.caption().trim())).findFirst().orElse(null);
        if (caption == null) throw new HandyFlowException("That statement line is not on the lead schedule", HttpStatus.BAD_REQUEST, "INVALID");
        jdbc.update("INSERT INTO ap_flux_explanations (tenant_id, engagement_id, caption, explanation, created_by) VALUES (?,?,?,?,?)", t.getValue(), engagementId, caption, b.text().trim(), by);
        return flux(t, engagementId);
    }

    private Settings settings(TenantId t, UUID engagementId) {
        List<Settings> s = jdbc.query("SELECT percent_threshold, amount_threshold FROM ap_flux_settings WHERE tenant_id = ? AND engagement_id = ?",
                (rs, i) -> new Settings(rs.getBigDecimal(1), rs.getBigDecimal(2)), t.getValue(), engagementId);
        return s.isEmpty() ? new Settings(null, null) : s.get(0);
    }

    private String exists(TenantId t, UUID engagementId) {
        List<String> s = jdbc.query("SELECT status FROM ap_engagements WHERE tenant_id = ? AND id = ?", (rs, i) -> rs.getString(1), t.getValue(), engagementId);
        if (s.isEmpty()) throw new ResourceNotFoundException("Engagement", engagementId.toString());
        return s.get(0);
    }

    private static void bad(String problem) {
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INVALID");
    }
}
