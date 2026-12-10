package za.co.handyflow.platform.auditpractice.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

/** The layout of an engagement's statement lines and the draft statements worked out from the latest trial balances. Every query is limited to the firm. */
@Service("auditPracticeStatementService")
@RequiredArgsConstructor
public class StatementService {

    public record Line(UUID id, String caption, String cls, String section, int sortOrder, String tagElement) {}
    public record Body(String caption, String cls, String section, Integer sortOrder, String tagElement) {}

    private final JdbcTemplate jdbc;
    private final TrialBalanceService trialBalances;

    @Transactional(readOnly = true)
    public List<Line> lines(TenantId t, UUID engagementId) {
        status(t, engagementId);
        return jdbc.query("SELECT id, caption, class, section, sort_order, tag_element FROM ap_fs_lines WHERE tenant_id = ? AND engagement_id = ? ORDER BY sort_order, lower(caption)",
                (rs, i) -> new Line(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getInt(5), rs.getString(6)), t.getValue(), engagementId);
    }

    @Transactional
    public List<Line> add(TenantId t, UUID engagementId, Body b, UUID by) {
        bad(WorkpaperRules.openProblem(status(t, engagementId)));
        bad(StatementRules.defProblem(b.caption(), b.cls(), b.section(), b.sortOrder(), b.tagElement()));
        Integer same = jdbc.queryForObject("SELECT count(*) FROM ap_fs_lines WHERE tenant_id = ? AND engagement_id = ? AND lower(caption) = lower(?)", Integer.class, t.getValue(), engagementId, b.caption().trim());
        if (same != null && same > 0) bad("That statement line is already laid out");
        jdbc.update("INSERT INTO ap_fs_lines (tenant_id, engagement_id, caption, class, section, sort_order, tag_element, created_by) VALUES (?,?,?,?,?,?,?,?)",
                t.getValue(), engagementId, b.caption().trim(), b.cls(), b.section().trim(), b.sortOrder() == null ? 0 : b.sortOrder(), tag(b.tagElement()), by);
        return lines(t, engagementId);
    }

    @Transactional
    public List<Line> edit(TenantId t, UUID engagementId, UUID id, Body b) {
        bad(WorkpaperRules.openProblem(status(t, engagementId)));
        bad(StatementRules.defProblem(b.caption(), b.cls(), b.section(), b.sortOrder(), b.tagElement()));
        Integer same = jdbc.queryForObject("SELECT count(*) FROM ap_fs_lines WHERE tenant_id = ? AND engagement_id = ? AND lower(caption) = lower(?) AND id <> ?", Integer.class, t.getValue(), engagementId, b.caption().trim(), id);
        if (same != null && same > 0) bad("That statement line is already laid out");
        int n = jdbc.update("UPDATE ap_fs_lines SET caption = ?, class = ?, section = ?, sort_order = ?, tag_element = ? WHERE tenant_id = ? AND engagement_id = ? AND id = ?",
                b.caption().trim(), b.cls(), b.section().trim(), b.sortOrder() == null ? 0 : b.sortOrder(), tag(b.tagElement()), t.getValue(), engagementId, id);
        if (n == 0) throw new ResourceNotFoundException("Statement line", id.toString());
        return lines(t, engagementId);
    }

    @Transactional
    public List<Line> remove(TenantId t, UUID engagementId, UUID id) {
        bad(WorkpaperRules.openProblem(status(t, engagementId)));
        int n = jdbc.update("DELETE FROM ap_fs_lines WHERE tenant_id = ? AND engagement_id = ? AND id = ?", t.getValue(), engagementId, id);
        if (n == 0) throw new ResourceNotFoundException("Statement line", id.toString());
        return lines(t, engagementId);
    }

    /** The draft statements from the latest current and prior trial balances and the layout. Worked out each time; nothing is stored. */
    @Transactional(readOnly = true)
    public StatementRules.Draft draft(TenantId t, UUID engagementId) {
        status(t, engagementId);
        TrialBalanceService.LeadSchedule lead = trialBalances.lead(t, engagementId);
        List<StatementRules.Def> defs = lines(t, engagementId).stream().map(l -> new StatementRules.Def(l.caption(), l.cls(), l.section(), l.sortOrder(), l.tagElement())).toList();
        return StatementRules.build(lead.rows(), defs, lead.current() != null, lead.prior() != null, lead.current() == null ? null : lead.current().periodEnd(), lead.prior() == null ? null : lead.prior().periodEnd());
    }

    private static String tag(String s) { return s == null || s.isBlank() ? null : s.trim(); }

    private String status(TenantId t, UUID engagementId) {
        List<String> s = jdbc.query("SELECT status FROM ap_engagements WHERE tenant_id = ? AND id = ?", (rs, i) -> rs.getString(1), t.getValue(), engagementId);
        if (s.isEmpty()) throw new ResourceNotFoundException("Engagement", engagementId.toString());
        return s.get(0);
    }

    private static void bad(String problem) {
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INVALID");
    }
}
