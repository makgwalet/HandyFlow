package za.co.handyflow.platform.hr.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.hr.domain.model.PayslipNoteRules;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

/** Notes from payroll staff to one employee about one payslip. Every query is limited to the company. */
@Service
@RequiredArgsConstructor
public class PayslipNoteService {

    public record Note(UUID id, UUID employeeId, String note, java.time.Instant createdAt, java.time.Instant withdrawnAt) {}
    /** What an employee sees: only the words and the date. */
    public record OwnNote(UUID id, String note, java.time.Instant createdAt) {}

    private final JdbcTemplate jdbc;

    @Transactional
    public Note add(TenantId tenantId, UUID runId, UUID employeeId, String note, UUID actor) {
        if (actor == null) throw new org.springframework.security.access.AccessDeniedException("Your user could not be identified, so this step cannot be recorded.");
        String status = runStatus(tenantId, runId);
        String bad = PayslipNoteRules.runProblem(status);
        if (bad == null) bad = PayslipNoteRules.problem(note);
        if (bad != null) throw new IllegalArgumentException(bad);
        Integer onRun = jdbc.queryForObject("SELECT count(*) FROM hr_payslips WHERE tenant_id = ? AND pay_run_id = ? AND employee_id = ?", Integer.class,
                tenantId.getValue(), runId, employeeId);
        if (onRun == null || onRun == 0) throw new ResourceNotFoundException("Payslip", employeeId.toString());
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO hr_payslip_notes (id, tenant_id, pay_run_id, employee_id, note, created_by) VALUES (?, ?, ?, ?, ?, ?)",
                id, tenantId.getValue(), runId, employeeId, note.trim(), actor);
        return new Note(id, employeeId, note.trim(), java.time.Instant.now(), null);
    }

    /** Payroll staff see every note of the run, withdrawn ones included, so what was told to whom is never lost. */
    @Transactional(readOnly = true)
    public List<Note> forRun(TenantId tenantId, UUID runId) {
        runStatus(tenantId, runId);
        return jdbc.query("SELECT id, employee_id, note, created_at, withdrawn_at FROM hr_payslip_notes WHERE tenant_id = ? AND pay_run_id = ? ORDER BY created_at, id",
                (rs, i) -> new Note(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3),
                        rs.getTimestamp(4).toInstant(), rs.getTimestamp(5) == null ? null : rs.getTimestamp(5).toInstant()),
                tenantId.getValue(), runId);
    }

    @Transactional
    public void withdraw(TenantId tenantId, UUID noteId, UUID actor) {
        if (actor == null) throw new org.springframework.security.access.AccessDeniedException("Your user could not be identified, so this step cannot be recorded.");
        int n = jdbc.update("UPDATE hr_payslip_notes SET withdrawn_by = ?, withdrawn_at = now() WHERE tenant_id = ? AND id = ? AND withdrawn_at IS NULL",
                actor, tenantId.getValue(), noteId);
        if (n == 0) throw new ResourceNotFoundException("Payslip note", noteId.toString());
    }

    /** The notes on this person's own payslip, when its run is issued and they were not withdrawn. The caller has already shown the payslip is the person's own. */
    @Transactional(readOnly = true)
    public List<OwnNote> ownNotes(TenantId tenantId, UUID runId, UUID employeeId) {
        if (!PayslipNoteRules.visibleToEmployee(runStatus(tenantId, runId))) return List.of();
        return jdbc.query("SELECT id, note, created_at FROM hr_payslip_notes WHERE tenant_id = ? AND pay_run_id = ? AND employee_id = ? AND withdrawn_at IS NULL ORDER BY created_at, id",
                (rs, i) -> new OwnNote(rs.getObject(1, UUID.class), rs.getString(2), rs.getTimestamp(3).toInstant()),
                tenantId.getValue(), runId, employeeId);
    }

    private String runStatus(TenantId tenantId, UUID runId) {
        List<String> s = jdbc.queryForList("SELECT status FROM hr_pay_runs WHERE tenant_id = ? AND id = ?", String.class, tenantId.getValue(), runId);
        if (s.isEmpty()) throw new ResourceNotFoundException("PayRun", runId.toString());
        return s.get(0);
    }
}
