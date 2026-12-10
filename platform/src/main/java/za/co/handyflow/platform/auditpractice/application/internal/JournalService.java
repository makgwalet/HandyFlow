package za.co.handyflow.platform.auditpractice.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.auditpractice.application.internal.JournalRules.*;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Journal listings of an engagement and testing them by the firm's criteria. Listings are never edited. Every query is limited to the firm. */
@Service
@RequiredArgsConstructor
public class JournalService {

    public static final int SHOWN = 200;

    public record Summary(UUID id, String ref, String label, String sourceNote, int lines, int entries, int unbalancedEntries, LocalDate firstDate, LocalDate lastDate, BigDecimal totalDebit, BigDecimal totalCredit, OffsetDateTime importedAt) {}
    public record ImportBody(String label, String sourceNote, String text) {}
    public record RunResult(String criteria, int entries, int matched, List<Hit> shown, boolean truncated) {}
    public record SampleBody(String title, UUID stepId, UUID workpaperId, Criteria criteria) {}

    private final JdbcTemplate jdbc;
    private final SampleService samples;

    @Transactional(readOnly = true)
    public List<Summary> list(TenantId t, UUID engagementId) {
        status(t, engagementId);
        List<UUID> ids = jdbc.query("SELECT id FROM ap_journal_imports WHERE tenant_id = ? AND engagement_id = ? ORDER BY seq DESC", (rs, i) -> rs.getObject(1, UUID.class), t.getValue(), engagementId);
        List<Summary> out = new ArrayList<>();
        for (UUID id : ids) out.add(summary(t, engagementId, id));
        return out;
    }

    @Transactional(readOnly = true)
    public Summary summary(TenantId t, UUID engagementId, UUID id) {
        status(t, engagementId);
        List<Object[]> h = jdbc.query("SELECT seq, label, source_note, line_count, created_at FROM ap_journal_imports WHERE tenant_id = ? AND engagement_id = ? AND id = ?",
                (rs, i) -> new Object[]{rs.getInt(1), rs.getString(2), rs.getString(3), rs.getInt(4), rs.getObject(5, OffsetDateTime.class)}, t.getValue(), engagementId, id);
        if (h.isEmpty()) throw new ResourceNotFoundException("Journal listing", id.toString());
        Object[] a = jdbc.query("SELECT count(DISTINCT lower(entry_no)), min(posted_on), max(posted_on), COALESCE(sum(debit), 0), COALESCE(sum(credit), 0) FROM ap_journal_lines WHERE tenant_id = ? AND import_id = ?",
                (rs, i) -> new Object[]{rs.getInt(1), rs.getObject(2, LocalDate.class), rs.getObject(3, LocalDate.class), rs.getBigDecimal(4), rs.getBigDecimal(5)}, t.getValue(), id).get(0);
        Integer ub = jdbc.queryForObject("SELECT count(*) FROM (SELECT lower(entry_no) FROM ap_journal_lines WHERE tenant_id = ? AND import_id = ? GROUP BY lower(entry_no) HAVING sum(debit) <> sum(credit)) x", Integer.class, t.getValue(), id);
        Object[] r = h.get(0);
        return new Summary(id, String.format("JE-%03d", (Integer) r[0]), (String) r[1], (String) r[2], (Integer) r[3], (Integer) a[0], ub == null ? 0 : ub, (LocalDate) a[1], (LocalDate) a[2], (BigDecimal) a[3], (BigDecimal) a[4], (OffsetDateTime) r[4]);
    }

    @Transactional
    public Summary importListing(TenantId t, UUID engagementId, ImportBody b, UUID by) {
        bad(WorkpaperRules.openProblem(status(t, engagementId)));
        bad(JournalRules.importProblem(b.label()));
        Parsed p = JournalRules.parse(b.text());
        if (!p.problems().isEmpty()) bad("The journal listing could not be read: " + String.join(" ", p.problems()));
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> { }, t.getValue() + ":ap-journal:" + engagementId);
        Integer next = jdbc.queryForObject("SELECT COALESCE(MAX(seq), 0) + 1 FROM ap_journal_imports WHERE tenant_id = ? AND engagement_id = ?", Integer.class, t.getValue(), engagementId);
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO ap_journal_imports (id, tenant_id, engagement_id, seq, label, source_note, line_count, created_by) VALUES (?,?,?,?,?,?,?,?)",
                id, t.getValue(), engagementId, next, b.label().trim(), b.sourceNote() == null || b.sourceNote().isBlank() ? null : b.sourceNote().trim(), p.lines().size(), by);
        List<Object[]> rows = new ArrayList<>();
        int seq = 0;
        for (Line l : p.lines()) rows.add(new Object[]{t.getValue(), id, ++seq, l.entryNo(), l.postedOn(), l.accountCode(), l.description(), l.debit(), l.credit(), l.postedBy()});
        jdbc.batchUpdate("INSERT INTO ap_journal_lines (tenant_id, import_id, seq, entry_no, posted_on, account_code, description, debit, credit, posted_by) VALUES (?,?,?,?,?,?,?,?,?,?)", rows);
        return summary(t, engagementId, id);
    }

    @Transactional(readOnly = true)
    public RunResult run(TenantId t, UUID engagementId, UUID id, Criteria c) {
        Summary s = summary(t, engagementId, id);
        bad(JournalRules.criteriaProblem(c));
        List<Hit> hits = JournalRules.run(lines(t, id), c);
        List<Hit> shown = hits.size() > SHOWN ? hits.subList(0, SHOWN) : hits;
        return new RunResult(JournalRules.describe(c), s.entries(), hits.size(), new ArrayList<>(shown), hits.size() > SHOWN);
    }

    /** Whole-listing analysis: first-digit pattern, possible duplicates, gaps in entry numbers. Changes nothing. */
    @Transactional(readOnly = true)
    public JournalAnalysis.Result analyse(TenantId t, UUID engagementId, UUID id, Integer windowDays) {
        summary(t, engagementId, id);
        bad(JournalAnalysis.windowProblem(windowDays));
        return JournalAnalysis.analyse(lines(t, id), windowDays == null ? 0 : windowDays);
    }

    /** Makes a judgmental sample of the entries that meet the criteria, so each can be tested and concluded on like any other sample. */
    @Transactional
    public SampleService.Detail toSample(TenantId t, UUID engagementId, UUID id, SampleBody b, UUID by) {
        bad(WorkpaperRules.openProblem(status(t, engagementId)));
        Summary s = summary(t, engagementId, id);
        bad(JournalRules.criteriaProblem(b.criteria()));
        List<Hit> hits = JournalRules.run(lines(t, id), b.criteria());
        if (hits.isEmpty()) bad("No entries meet those criteria");
        if (hits.size() > SampleRules.MAX_ITEMS) bad(hits.size() + " entries meet those criteria; narrow them to " + SampleRules.MAX_ITEMS + " or fewer");
        StringBuilder text = new StringBuilder();
        for (Hit h : hits) text.append(clean(h.entryNo())).append('\t').append(h.description() == null ? "" : clean(h.description())).append('\t').append(h.debit().toPlainString()).append('\n');
        SampleService.Detail d = samples.create(t, engagementId, new SampleService.Body(b.title(), b.stepId(), b.workpaperId(),
                "Journal entries in " + s.ref() + " " + s.label() + " (" + s.entries() + " entries)", s.entries(), null,
                "Entries that are " + JournalRules.describe(b.criteria()) + " (" + ("ALL".equals(b.criteria().mode()) ? "all criteria" : "any criterion") + ")"), by);
        samples.addItems(t, engagementId, d.id(), text.toString());
        return samples.detail(t, engagementId, d.id());
    }

    private List<Line> lines(TenantId t, UUID id) {
        return jdbc.query("SELECT entry_no, posted_on, account_code, description, debit, credit, posted_by FROM ap_journal_lines WHERE tenant_id = ? AND import_id = ? ORDER BY seq",
                (rs, i) -> new Line(rs.getString(1), rs.getObject(2, LocalDate.class), rs.getString(3), rs.getString(4), rs.getBigDecimal(5), rs.getBigDecimal(6), rs.getString(7)), t.getValue(), id);
    }

    private static String clean(String s) { return s.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ').trim(); }

    private String status(TenantId t, UUID engagementId) {
        List<String> s = jdbc.query("SELECT status FROM ap_engagements WHERE tenant_id = ? AND id = ?", (rs, i) -> rs.getString(1), t.getValue(), engagementId);
        if (s.isEmpty()) throw new ResourceNotFoundException("Engagement", engagementId.toString());
        return s.get(0);
    }

    private static void bad(String problem) {
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INVALID");
    }
}
