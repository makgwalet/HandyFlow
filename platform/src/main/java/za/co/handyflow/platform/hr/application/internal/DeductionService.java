package za.co.handyflow.platform.hr.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import za.co.handyflow.platform.evidence.application.EvidenceFacade;
import za.co.handyflow.platform.evidence.dto.EvidenceResponse;
import za.co.handyflow.platform.hr.domain.model.DeductionRules;
import za.co.handyflow.platform.hr.domain.model.DeductionRules.Due;
import za.co.handyflow.platform.hr.domain.model.DeductionRules.Take;
import za.co.handyflow.platform.hr.domain.model.ErEvidenceRules;
import za.co.handyflow.platform.hr.dto.DeductionDtos;
import za.co.handyflow.platform.shared.BusinessTime;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

/**
 * Agreed deductions from net pay. Nothing is taken until one is entered, with the consent or order it rests on named. A deduction is never
 * edited away: it is paused, resumed or cancelled with a reason, and every step is kept. What each pay run took is kept per run and replaced
 * when that run is calculated again, so recalculating gives the same answer.
 */
@Service
@RequiredArgsConstructor
public class DeductionService {

    private final JdbcTemplate jdbc;
    private final EvidenceFacade evidence;

    private static final String SELECT = """
            SELECT d.*, e.first_name, e.last_name,
                   COALESCE((SELECT SUM(t.amount) FROM hr_deduction_takes t JOIN hr_pay_runs r ON r.id = t.pay_run_id
                              WHERE t.deduction_id = d.id AND r.status NOT IN ('DRAFT','PROCESSING','CANCELLED')), 0) AS taken
              FROM hr_deductions d JOIN hr_employees e ON e.id = d.employee_id AND e.tenant_id = d.tenant_id
             WHERE d.tenant_id = ? """;

    private DeductionDtos.View view(java.sql.ResultSet rs, int files) throws java.sql.SQLException {
        BigDecimal total = rs.getBigDecimal("total_owed"), taken = rs.getBigDecimal("taken");
        return new DeductionDtos.View(rs.getObject("id", UUID.class), rs.getObject("employee_id", UUID.class),
                rs.getString("first_name") + " " + rs.getString("last_name"), rs.getString("kind"), DeductionRules.label(rs.getString("kind")),
                rs.getString("description"), rs.getBigDecimal("instalment"), total, taken, DeductionRules.balance(total, taken),
                rs.getDate("start_date").toLocalDate(), rs.getInt("priority"), rs.getString("consent_ref"), rs.getString("status"), files,
                rs.getTimestamp("created_at").toInstant(), rs.getTimestamp("ended_at") == null ? null : rs.getTimestamp("ended_at").toInstant(), rs.getString("end_reason"));
    }

    private int fileCount(TenantId tenantId, UUID id) { return evidence.listRestricted(tenantId, DeductionRules.SOURCE, DeductionRules.ENTITY, id).size(); }

    @Transactional(readOnly = true)
    public List<DeductionDtos.View> list(TenantId tenantId, UUID employeeId, String status) {
        StringBuilder sql = new StringBuilder(SELECT);
        List<Object> args = new ArrayList<>(List.of(tenantId.getValue()));
        if (employeeId != null) { sql.append(" AND d.employee_id = ?"); args.add(employeeId); }
        if (status != null && !status.isBlank()) { sql.append(" AND d.status = ?"); args.add(status); }
        sql.append(" ORDER BY d.created_at DESC LIMIT 500");
        return jdbc.query(sql.toString(), (rs, i) -> view(rs, 0), args.toArray());
    }

    @Transactional(readOnly = true)
    public DeductionDtos.Detail detail(TenantId tenantId, UUID id) {
        DeductionDtos.View v = one(tenantId, id);
        List<DeductionDtos.Event> events = jdbc.query("SELECT event, detail, reason, at FROM hr_deduction_events WHERE tenant_id = ? AND deduction_id = ? ORDER BY at",
                (rs, i) -> new DeductionDtos.Event(rs.getString(1), rs.getString(2), rs.getString(3), rs.getTimestamp(4).toInstant()), tenantId.getValue(), id);
        return new DeductionDtos.Detail(v, events);
    }

    private DeductionDtos.View one(TenantId tenantId, UUID id) {
        List<DeductionDtos.View> l = jdbc.query(SELECT + " AND d.id = ?", (rs, i) -> view(rs, 0), tenantId.getValue(), id);
        if (l.isEmpty()) throw new ResourceNotFoundException("Deduction", String.valueOf(id));
        DeductionDtos.View v = l.get(0);
        return new DeductionDtos.View(v.id(), v.employeeId(), v.employeeName(), v.kind(), v.kindLabel(), v.description(), v.instalment(), v.totalOwed(), v.taken(),
                v.balance(), v.startDate(), v.priority(), v.consentRef(), v.status(), fileCount(tenantId, id), v.createdAt(), v.endedAt(), v.endReason());
    }

    private void event(TenantId tenantId, UUID id, String event, String detail, String reason, UUID actor) {
        jdbc.update("INSERT INTO hr_deduction_events (tenant_id, deduction_id, event, detail, reason, actor) VALUES (?, ?, ?, ?, ?, ?)",
                tenantId.getValue(), id, event, detail, reason == null ? null : reason.trim(), actor);
    }

    @Transactional
    public DeductionDtos.View add(TenantId tenantId, UUID employeeId, DeductionDtos.AddRequest req, UUID actor) {
        if (actor == null) throw new AccessDeniedException("Your user could not be identified, so this step cannot be recorded.");
        List<Object[]> emp = jdbc.query("SELECT user_id, start_date FROM hr_employees WHERE tenant_id = ? AND id = ?",
                (rs, i) -> new Object[]{rs.getObject(1, UUID.class), rs.getDate(2) == null ? null : rs.getDate(2).toLocalDate()}, tenantId.getValue(), employeeId);
        if (emp.isEmpty()) throw new IllegalArgumentException("That employee was not found.");
        String problem = DeductionRules.addProblem(req.kind(), req.description(), req.instalment(), req.totalOwed(), req.startDate(), req.priority(), req.consentRef(),
                BusinessTime.sastToday(), (LocalDate) emp.get(0)[1], actor.equals(emp.get(0)[0]));
        if (problem != null) {
            if (problem.startsWith("You cannot")) throw new AccessDeniedException(problem);
            throw new IllegalArgumentException(problem);
        }
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO hr_deductions (id, tenant_id, employee_id, kind, description, instalment, total_owed, start_date, priority, consent_ref, created_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""", id, tenantId.getValue(), employeeId, req.kind(), req.description().trim(), req.instalment(), req.totalOwed(),
                req.startDate(), req.priority() == null ? 100 : req.priority(), req.consentRef().trim(), actor);
        event(tenantId, id, "ENTERED", DeductionRules.label(req.kind()) + ", " + req.instalment() + " each pay" + (req.totalOwed() == null ? "" : ", " + req.totalOwed() + " in all"), null, actor);
        return one(tenantId, id);
    }

    @Transactional
    public DeductionDtos.View setStatus(TenantId tenantId, UUID id, String to, String reason, UUID actor) {
        if (actor == null) throw new AccessDeniedException("Your user could not be identified, so this step cannot be recorded.");
        DeductionDtos.View v = one(tenantId, id);
        String problem = DeductionRules.statusChangeProblem(v.status(), to, reason);
        if (problem != null) throw new IllegalArgumentException(problem);
        if (DeductionRules.CANCELLED.equals(to))
            jdbc.update("UPDATE hr_deductions SET status = ?, ended_at = NOW(), end_reason = ? WHERE tenant_id = ? AND id = ?", to, reason.trim(), tenantId.getValue(), id);
        else
            jdbc.update("UPDATE hr_deductions SET status = ? WHERE tenant_id = ? AND id = ?", to, tenantId.getValue(), id);
        event(tenantId, id, switch (to) { case DeductionRules.PAUSED -> "PAUSED"; case DeductionRules.CANCELLED -> "CANCELLED"; default -> "RESUMED"; }, null, reason, actor);
        return one(tenantId, id);
    }

    @Transactional
    public DeductionDtos.View changeInstalment(TenantId tenantId, UUID id, DeductionDtos.InstalmentRequest req, UUID actor) {
        if (actor == null) throw new AccessDeniedException("Your user could not be identified, so this step cannot be recorded.");
        DeductionDtos.View v = one(tenantId, id);
        if (DeductionRules.CANCELLED.equals(v.status())) throw new IllegalArgumentException("This deduction has been cancelled and cannot be changed.");
        String problem = DeductionRules.instalmentProblem(req.instalment(), v.totalOwed(), req.reason());
        if (problem != null) throw new IllegalArgumentException(problem);
        jdbc.update("UPDATE hr_deductions SET instalment = ? WHERE tenant_id = ? AND id = ?", req.instalment(), tenantId.getValue(), id);
        event(tenantId, id, "CHANGED", "Amount each pay " + v.instalment() + " to " + req.instalment(), req.reason(), actor);
        return one(tenantId, id);
    }

    // ── Pay runs ──────────────────────────────────────────────────────────

    /**
     * What a pay run may take, per employee: active deductions that have started by the end of the period and still owe something. What this run took
     * before is cleared first, so calculating a run again gives the same answer.
     */
    @Transactional
    public Map<UUID, List<Due>> dueFor(TenantId tenantId, UUID payRunId, LocalDate periodEnd) {
        jdbc.update("DELETE FROM hr_deduction_takes WHERE tenant_id = ? AND pay_run_id = ?", tenantId.getValue(), payRunId);
        Map<UUID, List<Due>> out = new HashMap<>();
        jdbc.query("""
                SELECT d.id, d.employee_id, d.description, d.priority, d.created_at, d.instalment, d.total_owed,
                       COALESCE((SELECT SUM(t.amount) FROM hr_deduction_takes t JOIN hr_pay_runs r ON r.id = t.pay_run_id
                                  WHERE t.deduction_id = d.id AND r.status NOT IN ('DRAFT','PROCESSING','CANCELLED')), 0) AS taken
                  FROM hr_deductions d WHERE d.tenant_id = ? AND d.status = 'ACTIVE' AND d.start_date <= ?""", rs -> {
            BigDecimal total = rs.getBigDecimal("total_owed");
            BigDecimal balance = DeductionRules.balance(total, rs.getBigDecimal("taken"));
            if (balance != null && balance.signum() <= 0) return;
            out.computeIfAbsent(rs.getObject("employee_id", UUID.class), k -> new ArrayList<>()).add(new Due(rs.getObject("id", UUID.class),
                    rs.getString("description"), rs.getInt("priority"), rs.getTimestamp("created_at").toInstant(), rs.getBigDecimal("instalment"), balance));
        }, tenantId.getValue(), periodEnd);
        return out;
    }

    /** Keeps what a run took from one employee. */
    @Transactional
    public void record(TenantId tenantId, UUID payRunId, UUID employeeId, List<Take> takes) {
        for (Take t : takes) {
            if (t.amount().signum() <= 0) continue;
            jdbc.update("INSERT INTO hr_deduction_takes (tenant_id, deduction_id, pay_run_id, employee_id, amount, due) VALUES (?, ?, ?, ?, ?, ?)",
                    tenantId.getValue(), t.id(), payRunId, employeeId, t.amount(), t.due());
        }
    }

    // ── Consent files ─────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<EvidenceResponse> files(TenantId tenantId, UUID id) {
        one(tenantId, id);
        return evidence.listRestricted(tenantId, DeductionRules.SOURCE, DeductionRules.ENTITY, id);
    }

    @Transactional
    public EvidenceResponse addFile(TenantId tenantId, UUID id, MultipartFile file, UUID actor, String actorName) {
        if (actor == null) throw new AccessDeniedException("Your user could not be identified, so this step cannot be recorded.");
        DeductionDtos.View v = one(tenantId, id);
        if (DeductionRules.CANCELLED.equals(v.status())) throw new IllegalArgumentException("This deduction has been cancelled and cannot be changed.");
        String name = ErEvidenceRules.safeName(file == null ? null : file.getOriginalFilename());
        String problem = DeductionRules.fileProblem(name, file == null ? 0 : file.getSize(), head(file), v.files());
        if (problem != null) throw new IllegalArgumentException(problem);
        EvidenceResponse saved = evidence.attachRestricted(tenantId, new Named(file, name, ErEvidenceRules.contentType(name)), "CONSENT",
                DeductionRules.SOURCE, DeductionRules.ENTITY, id, actor, actorName);
        event(tenantId, id, "FILE_ADDED", name, null, actor);
        return saved;
    }

    @Transactional
    public EvidenceFacade.DownloadedEvidence download(TenantId tenantId, UUID id, UUID evidenceId) {
        one(tenantId, id);
        return evidence.downloadRestricted(tenantId, DeductionRules.SOURCE, DeductionRules.ENTITY, id, evidenceId);
    }

    @Transactional
    public void removeFile(TenantId tenantId, UUID id, UUID evidenceId, String reason, UUID actor) {
        if (actor == null) throw new AccessDeniedException("Your user could not be identified, so this step cannot be recorded.");
        String problem = DeductionRules.reasonProblem(reason);
        if (problem != null) throw new IllegalArgumentException(problem);
        one(tenantId, id);
        EvidenceResponse file = evidence.listRestricted(tenantId, DeductionRules.SOURCE, DeductionRules.ENTITY, id).stream()
                .filter(e -> e.id().equals(evidenceId)).findFirst().orElseThrow(() -> new ResourceNotFoundException("Evidence", String.valueOf(evidenceId)));
        evidence.detachRestricted(tenantId, DeductionRules.SOURCE, DeductionRules.ENTITY, id, evidenceId);
        event(tenantId, id, "FILE_REMOVED", file.fileName(), reason, actor);
    }

    private static byte[] head(MultipartFile file) {
        if (file == null || file.isEmpty()) return new byte[0];
        try (InputStream in = file.getInputStream()) {
            return in.readNBytes(ErEvidenceRules.HEAD_BYTES);
        } catch (IOException e) {
            throw new IllegalArgumentException("The file could not be read.");
        }
    }

    private record Named(MultipartFile inner, String name, String type) implements MultipartFile {
        @Override public String getName() { return inner.getName(); }
        @Override public String getOriginalFilename() { return name; }
        @Override public String getContentType() { return type; }
        @Override public boolean isEmpty() { return inner.isEmpty(); }
        @Override public long getSize() { return inner.getSize(); }
        @Override public byte[] getBytes() throws IOException { return inner.getBytes(); }
        @Override public InputStream getInputStream() throws IOException { return inner.getInputStream(); }
        @Override public void transferTo(java.io.File dest) throws IOException { inner.transferTo(dest); }
    }
}
