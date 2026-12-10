package za.co.handyflow.platform.auditpractice.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** Judgmental samples of an engagement: items chosen by the auditor, tested one by one. Every query is limited to the firm. */
@Service
@RequiredArgsConstructor
public class SampleService {

    public record Row(UUID id, String ref, String title, String status, int items, int tested, int exceptions) {}
    public record Item(UUID id, int seq, String itemRef, String description, BigDecimal amount, String result, String note) {}
    public record Detail(UUID id, String ref, String title, UUID stepId, UUID workpaperId, String populationDesc, Integer populationCount, BigDecimal populationValue, String selectionBasis,
                         String status, String conclusion, String selectionMethod, Long seed, String populationHash, List<Item> items, int tested, int exceptions, BigDecimal sampleValue, BigDecimal coveragePercent, BigDecimal exceptionRate) {}
    public record Body(String title, UUID stepId, UUID workpaperId, String populationDesc, Integer populationCount, BigDecimal populationValue, String selectionBasis) {}
    public record ImportResult(int added, int skippedExisting, List<String> problems, Detail detail) {}
    public record SelectBody(String title, UUID stepId, UUID workpaperId, String populationDesc, String note, String method, Integer size, Long seed, String text, BigDecimal threshold, String bands, String sizes) {}
    public record ResultBody(String result, String note) {}

    private final JdbcTemplate jdbc;

    @Transactional(readOnly = true)
    public List<Row> list(TenantId t, UUID engagementId) {
        status(t, engagementId);
        return jdbc.query("SELECT s.id, s.seq, s.title, s.status, "
                        + "(SELECT count(*) FROM ap_sample_items i WHERE i.tenant_id = s.tenant_id AND i.sample_id = s.id), "
                        + "(SELECT count(*) FROM ap_sample_items i WHERE i.tenant_id = s.tenant_id AND i.sample_id = s.id AND i.result <> 'PENDING'), "
                        + "(SELECT count(*) FROM ap_sample_items i WHERE i.tenant_id = s.tenant_id AND i.sample_id = s.id AND i.result = 'EXCEPTION') "
                        + "FROM ap_samples s WHERE s.tenant_id = ? AND s.engagement_id = ? ORDER BY s.seq",
                (rs, i) -> new Row(rs.getObject(1, UUID.class), String.format("SAMP-%03d", rs.getInt(2)), rs.getString(3), rs.getString(4), rs.getInt(5), rs.getInt(6), rs.getInt(7)), t.getValue(), engagementId);
    }

    @Transactional(readOnly = true)
    public Detail detail(TenantId t, UUID engagementId, UUID id) {
        status(t, engagementId);
        List<Object[]> s = jdbc.query("SELECT id, seq, title, step_id, workpaper_id, population_desc, population_count, population_value, selection_basis, status, conclusion, selection_method, seed, population_hash "
                        + "FROM ap_samples WHERE tenant_id = ? AND engagement_id = ? AND id = ?",
                (rs, i) -> new Object[]{rs.getObject(1, UUID.class), rs.getInt(2), rs.getString(3), rs.getObject(4, UUID.class), rs.getObject(5, UUID.class), rs.getString(6), (Integer) rs.getObject(7),
                        rs.getBigDecimal(8), rs.getString(9), rs.getString(10), rs.getString(11), rs.getString(12), (Long) rs.getObject(13), rs.getString(14)}, t.getValue(), engagementId, id);
        if (s.isEmpty()) throw new ResourceNotFoundException("Sample", id.toString());
        Object[] r = s.get(0);
        List<Item> items = jdbc.query("SELECT id, seq, item_ref, description, amount, result, note FROM ap_sample_items WHERE tenant_id = ? AND sample_id = ? ORDER BY seq",
                (rs, i) -> new Item(rs.getObject(1, UUID.class), rs.getInt(2), rs.getString(3), rs.getString(4), rs.getBigDecimal(5), rs.getString(6), rs.getString(7)), t.getValue(), id);
        int tested = items.stream().filter(x -> !"PENDING".equals(x.result())).toList().size();
        int exceptions = items.stream().filter(x -> "EXCEPTION".equals(x.result())).toList().size();
        BigDecimal value = null;
        for (Item x : items) if (x.amount() != null) value = value == null ? x.amount() : value.add(x.amount());
        return new Detail((UUID) r[0], String.format("SAMP-%03d", (Integer) r[1]), (String) r[2], (UUID) r[3], (UUID) r[4], (String) r[5], (Integer) r[6], (BigDecimal) r[7], (String) r[8], (String) r[9],
                (String) r[10], (String) r[11], (Long) r[12], (String) r[13], items, tested, exceptions, value, SampleRules.coveragePercent(value, (BigDecimal) r[7]), SampleRules.exceptionRate(exceptions, tested));
    }

    @Transactional
    public Detail create(TenantId t, UUID engagementId, Body b, UUID by) {
        bad(WorkpaperRules.openProblem(status(t, engagementId)));
        bad(SampleRules.sampleProblem(b.title(), b.populationDesc(), b.populationCount(), b.populationValue(), b.selectionBasis()));
        links(t, engagementId, b);
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> { }, t.getValue() + ":ap-sample:" + engagementId);
        Integer next = jdbc.queryForObject("SELECT COALESCE(MAX(seq), 0) + 1 FROM ap_samples WHERE tenant_id = ? AND engagement_id = ?", Integer.class, t.getValue(), engagementId);
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO ap_samples (id, tenant_id, engagement_id, seq, title, step_id, workpaper_id, population_desc, population_count, population_value, selection_basis, created_by) VALUES (?,?,?,?,?,?,?,?,?,?,?,?)",
                id, t.getValue(), engagementId, next, b.title().trim(), b.stepId(), b.workpaperId(), b.populationDesc().trim(), b.populationCount(), b.populationValue(), b.selectionBasis().trim(), by);
        return detail(t, engagementId, id);
    }

    /** Starts a sample by random or systematic selection from a pasted population. The seed is kept (one is drawn if none is given) so the selection can be repeated. */
    @Transactional
    public Detail select(TenantId t, UUID engagementId, SelectBody b, UUID by) {
        bad(WorkpaperRules.openProblem(status(t, engagementId)));
        if (b.title() == null || b.title().isBlank()) bad("Give the sample a title");
        if (b.populationDesc() == null || b.populationDesc().isBlank()) bad("Describe the population the sample is drawn from");
        SampleRules.Parsed p = SampleRules.parse(b.text(), SampleRules.MAX_POPULATION);
        if (!p.problems().isEmpty()) bad("The population could not be read: " + String.join(" ", p.problems()));
        bad(SampleRules.duplicateProblem(p.lines()));
        int size = b.size() == null ? 0 : b.size();
        boolean high = "HIGH_VALUE".equals(b.method());
        boolean strat = "STRATIFIED".equals(b.method());
        if (strat) bad(SampleRules.stratifiedProblem(p.lines(), b.bands(), b.sizes()));
        else if (high) bad(SampleRules.highValueProblem(p.lines(), b.threshold(), size));
        else bad(SampleRules.selectProblem(b.method(), size, p.lines().size()));
        if ("MONETARY_UNIT".equals(b.method())) bad(SampleRules.monetaryProblem(p.lines()));
        links(t, engagementId, new Body(b.title(), b.stepId(), b.workpaperId(), b.populationDesc(), null, null, "x"));
        List<SampleRules.Line> sorted = SampleRules.sortedPopulation(p.lines());
        long seed = b.seed() != null ? b.seed() : new java.security.SecureRandom().nextLong() & 0xFFFFFFFFL;
        List<SampleRules.Line> picked;
        String basis;
        if (strat) {
            var bands = SampleRules.parseBands(b.bands());
            var sizes = SampleRules.parseSizes(b.sizes());
            picked = SampleRules.pickStratified(sorted, bands, sizes, seed);
            basis = SampleRules.stratifiedBasis(bands, sizes, SampleRules.stratumCounts(sorted, bands), sorted.size(), seed, b.note());
        } else {
            picked = high ? SampleRules.pickHighValue(sorted, b.threshold(), size, seed) : SampleRules.pick(sorted, b.method(), size, seed);
            basis = high ? SampleRules.highValueBasis(b.threshold(), picked.size() - size, size, sorted.size(), seed, b.note())
                    : SampleRules.basisText(b.method(), size, sorted.size(), seed, b.note());
        }
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> { }, t.getValue() + ":ap-sample:" + engagementId);
        Integer next = jdbc.queryForObject("SELECT COALESCE(MAX(seq), 0) + 1 FROM ap_samples WHERE tenant_id = ? AND engagement_id = ?", Integer.class, t.getValue(), engagementId);
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO ap_samples (id, tenant_id, engagement_id, seq, title, step_id, workpaper_id, population_desc, population_count, population_value, selection_basis, selection_method, seed, population_hash, created_by) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                id, t.getValue(), engagementId, next, b.title().trim(), b.stepId(), b.workpaperId(), b.populationDesc().trim(), sorted.size(), SampleRules.populationValue(sorted),
                basis, b.method(), seed, SampleRules.populationHash(sorted), by);
        int seq = 0;
        for (SampleRules.Line l : picked)
            jdbc.update("INSERT INTO ap_sample_items (tenant_id, sample_id, seq, item_ref, description, amount) VALUES (?,?,?,?,?,?)", t.getValue(), id, ++seq, l.ref(), l.description(), l.amount());
        return detail(t, engagementId, id);
    }

    @Transactional
    public Detail edit(TenantId t, UUID engagementId, UUID id, Body b) {
        bad(WorkpaperRules.openProblem(status(t, engagementId)));
        bad(SampleRules.openProblem(sampleStatus(t, engagementId, id)));
        bad(SampleRules.sampleProblem(b.title(), b.populationDesc(), b.populationCount(), b.populationValue(), b.selectionBasis()));
        links(t, engagementId, b);
        jdbc.update("UPDATE ap_samples SET title = ?, step_id = ?, workpaper_id = ?, population_desc = ?, population_count = ?, population_value = ?, selection_basis = ? WHERE tenant_id = ? AND engagement_id = ? AND id = ?",
                b.title().trim(), b.stepId(), b.workpaperId(), b.populationDesc().trim(), b.populationCount(), b.populationValue(), b.selectionBasis().trim(), t.getValue(), engagementId, id);
        return detail(t, engagementId, id);
    }

    /** Adds the pasted items that are new to the sample; references already in it are skipped and counted, lines that cannot be read are listed. */
    @Transactional
    public ImportResult addItems(TenantId t, UUID engagementId, UUID id, String text) {
        bad(WorkpaperRules.openProblem(status(t, engagementId)));
        bad(SampleRules.openProblem(sampleStatus(t, engagementId, id)));
        SampleRules.Parsed p = SampleRules.parse(text);
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> { }, t.getValue() + ":ap-sample-items:" + id);
        int added = 0, skipped = 0;
        for (SampleRules.Line l : p.lines()) {
            int n = jdbc.update("INSERT INTO ap_sample_items (tenant_id, sample_id, seq, item_ref, description, amount) "
                            + "SELECT ?, ?, COALESCE(MAX(seq), 0) + 1, ?, ?, ? FROM ap_sample_items WHERE tenant_id = ? AND sample_id = ? "
                            + "HAVING NOT EXISTS (SELECT 1 FROM ap_sample_items WHERE tenant_id = ? AND sample_id = ? AND lower(item_ref) = lower(?))",
                    t.getValue(), id, l.ref(), l.description(), l.amount(), t.getValue(), id, t.getValue(), id, l.ref());
            if (n == 1) added++; else skipped++;
        }
        return new ImportResult(added, skipped, p.problems(), detail(t, engagementId, id));
    }

    @Transactional
    public Detail removeItem(TenantId t, UUID engagementId, UUID id, UUID itemId) {
        bad(WorkpaperRules.openProblem(status(t, engagementId)));
        bad(SampleRules.openProblem(sampleStatus(t, engagementId, id)));
        List<String> r = jdbc.query("SELECT result FROM ap_sample_items WHERE tenant_id = ? AND sample_id = ? AND id = ?", (rs, i) -> rs.getString(1), t.getValue(), id, itemId);
        if (r.isEmpty()) throw new ResourceNotFoundException("Sample item", itemId.toString());
        if (!"PENDING".equals(r.get(0))) throw new HandyFlowException("An item that has been tested stays in the sample", HttpStatus.CONFLICT, "STATE");
        jdbc.update("DELETE FROM ap_sample_items WHERE tenant_id = ? AND sample_id = ? AND id = ?", t.getValue(), id, itemId);
        return detail(t, engagementId, id);
    }

    @Transactional
    public Detail test(TenantId t, UUID engagementId, UUID id, UUID itemId, ResultBody b, UUID by) {
        bad(WorkpaperRules.openProblem(status(t, engagementId)));
        bad(SampleRules.openProblem(sampleStatus(t, engagementId, id)));
        bad(SampleRules.resultProblem(b.result(), b.note()));
        boolean pending = "PENDING".equals(b.result());
        int n = jdbc.update("UPDATE ap_sample_items SET result = ?, note = ?, tested_by = ?, tested_at = CASE WHEN ? THEN NULL ELSE now() END WHERE tenant_id = ? AND sample_id = ? AND id = ?",
                b.result(), blank(b.note()), pending ? null : by, pending, t.getValue(), id, itemId);
        if (n == 0) throw new ResourceNotFoundException("Sample item", itemId.toString());
        return detail(t, engagementId, id);
    }

    @Transactional
    public Detail complete(TenantId t, UUID engagementId, UUID id, String conclusion, UUID by) {
        bad(WorkpaperRules.openProblem(status(t, engagementId)));
        Detail d = detail(t, engagementId, id);
        int pending = d.items().size() - d.tested();
        bad(SampleRules.completeProblem(d.status(), d.items().size(), pending, conclusion));
        jdbc.update("UPDATE ap_samples SET status = 'COMPLETED', conclusion = ?, completed_by = ?, completed_at = now() WHERE tenant_id = ? AND engagement_id = ? AND id = ?", conclusion.trim(), by, t.getValue(), engagementId, id);
        return detail(t, engagementId, id);
    }

    // ---- helpers ----

    private void links(TenantId t, UUID engagementId, Body b) {
        if (b.stepId() != null && count("SELECT count(*) FROM ap_programme_steps WHERE tenant_id = ? AND engagement_id = ? AND id = ?", t.getValue(), engagementId, b.stepId()) == 0)
            throw new HandyFlowException("That programme step is not on this engagement", HttpStatus.BAD_REQUEST, "INVALID");
        if (b.workpaperId() != null && count("SELECT count(*) FROM ap_workpapers WHERE tenant_id = ? AND engagement_id = ? AND id = ?", t.getValue(), engagementId, b.workpaperId()) == 0)
            throw new HandyFlowException("That workpaper is not on this engagement", HttpStatus.BAD_REQUEST, "INVALID");
    }

    private String sampleStatus(TenantId t, UUID engagementId, UUID id) {
        List<String> s = jdbc.query("SELECT status FROM ap_samples WHERE tenant_id = ? AND engagement_id = ? AND id = ?", (rs, i) -> rs.getString(1), t.getValue(), engagementId, id);
        if (s.isEmpty()) throw new ResourceNotFoundException("Sample", id.toString());
        return s.get(0);
    }

    private int count(String sql, Object... args) {
        Integer n = jdbc.queryForObject(sql, Integer.class, args);
        return n == null ? 0 : n;
    }

    private String status(TenantId t, UUID engagementId) {
        List<String> s = jdbc.query("SELECT status FROM ap_engagements WHERE tenant_id = ? AND id = ?", (rs, i) -> rs.getString(1), t.getValue(), engagementId);
        if (s.isEmpty()) throw new ResourceNotFoundException("Engagement", engagementId.toString());
        return s.get(0);
    }

    private static void bad(String problem) {
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INVALID");
    }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
