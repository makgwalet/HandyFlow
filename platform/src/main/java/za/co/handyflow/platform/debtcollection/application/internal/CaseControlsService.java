package za.co.handyflow.platform.debtcollection.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.debtcollection.domain.model.CaseStatus;
import za.co.handyflow.platform.debtcollection.domain.model.DebtCollectionCase;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/** The per-tenant switch for controlled manual status changes (off by default) and the check that uses it. */
@Service
@RequiredArgsConstructor
public class CaseControlsService {

    public record Allowed(boolean controlled, List<CaseStatus> statuses) {}

    private final JdbcTemplate jdbc;

    @Transactional(readOnly = true)
    public boolean enabled(TenantId tenantId) {
        List<Boolean> rows = jdbc.query("SELECT controlled_transitions FROM debtcollection_case_controls WHERE tenant_id = ?", (rs, i) -> rs.getBoolean(1), tenantId.getValue());
        return !rows.isEmpty() && rows.get(0);
    }

    @Transactional(readOnly = true)
    public boolean requireWriteOffApproval(TenantId tenantId) {
        List<Boolean> rows = jdbc.query("SELECT require_write_off_approval FROM debtcollection_case_controls WHERE tenant_id = ?", (rs, i) -> rs.getBoolean(1), tenantId.getValue());
        return !rows.isEmpty() && rows.get(0);
    }

    /** Saves both switches. Each is off unless set. */
    @Transactional
    public void save(TenantId tenantId, boolean controlledTransitions, boolean requireWriteOffApproval, UUID userId) {
        jdbc.update("INSERT INTO debtcollection_case_controls (tenant_id, controlled_transitions, require_write_off_approval, updated_by, updated_at) VALUES (?, ?, ?, ?, now()) "
                + "ON CONFLICT (tenant_id) DO UPDATE SET controlled_transitions = EXCLUDED.controlled_transitions, require_write_off_approval = EXCLUDED.require_write_off_approval, "
                + "updated_by = EXCLUDED.updated_by, updated_at = now()", tenantId.getValue(), controlledTransitions, requireWriteOffApproval, userId);
    }

    @Transactional
    public void setEnabled(TenantId tenantId, boolean enabled, UUID userId) {
        jdbc.update("INSERT INTO debtcollection_case_controls (tenant_id, controlled_transitions, updated_by, updated_at) VALUES (?, ?, ?, now()) "
                + "ON CONFLICT (tenant_id) DO UPDATE SET controlled_transitions = EXCLUDED.controlled_transitions, updated_by = EXCLUDED.updated_by, updated_at = now()",
                tenantId.getValue(), enabled, userId);
    }

    private static boolean nothingOutstanding(DebtCollectionCase c) {
        return c.getTotalOutstanding() == null || c.getTotalOutstanding().compareTo(BigDecimal.ZERO) <= 0;
    }

    /** Throws when the switch is on and the move is not allowed. With the switch off it does nothing. */
    @Transactional(readOnly = true)
    public void checkManualMove(TenantId tenantId, DebtCollectionCase c, CaseStatus to) {
        // A write-off that needs a second person cannot be reached by simply choosing the status.
        if (to == CaseStatus.WRITTEN_OFF && requireWriteOffApproval(tenantId)) {
            throw new HandyFlowException("Write-offs need a second person. Submit a write-off request instead.", HttpStatus.CONFLICT, "APPROVAL_REQUIRED");
        }
        if (!enabled(tenantId)) return;
        String problem = CaseTransitionRules.problem(c.getStatus(), to, nothingOutstanding(c));
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, "STATUS_NOT_ALLOWED");
    }

    /** What the status picker should offer: everything but closed when the switch is off. */
    @Transactional(readOnly = true)
    public Allowed allowed(TenantId tenantId, DebtCollectionCase c) {
        boolean on = enabled(tenantId);
        List<CaseStatus> list;
        if (on) list = CaseTransitionRules.allowedTargets(c.getStatus(), nothingOutstanding(c)).stream().sorted(Comparator.naturalOrder()).toList();
        else list = java.util.Arrays.stream(CaseStatus.values()).filter(s -> s != CaseStatus.CLOSED && s != c.getStatus()).toList();
        return new Allowed(on, list);
    }
}
