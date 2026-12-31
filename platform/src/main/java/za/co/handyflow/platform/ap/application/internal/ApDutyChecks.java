package za.co.handyflow.platform.ap.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

/**
 * Applies {@link ApDutyRules} (finance patch F6). Counting who else holds a permission reads the identity tables directly,
 * as AP already does for the ledger; AP has no identity dependency and this is one count.
 */
@Slf4j
@Component
@RequiredArgsConstructor
class ApDutyChecks implements za.co.handyflow.platform.approvals.application.ApproverRule {

    private final JdbcTemplate jdbc;
    private final za.co.handyflow.platform.shared.SeparationOfDutiesChecker sod;
    private final ApBillEvents events;
    private final ApPaymentSettings settings;

    /** Active people in the tenant, other than {@code actor}, who hold {@code permission}. */
    long otherHolders(TenantId tenantId, String permission, UUID actor) { return otherHolders(tenantId, permission, permission, actor); }

    /** The same for a step that needs two permissions: people who hold both. */
    private long otherHolders(TenantId tenantId, String permission, String second, UUID actor) {
        Long n = jdbc.queryForObject("""
                SELECT count(*) FROM (
                SELECT u.id
                  FROM users u
                  JOIN user_roles ur ON ur.user_id = u.id
                  JOIN role_permissions rp ON rp.role_id = ur.role_id
                  JOIN permissions p ON p.id = rp.permission_id
                 WHERE u.tenant_id = ? AND u.status = 'ACTIVE' AND p.name IN (?, ?) AND u.id <> ?
                 GROUP BY u.id HAVING count(DISTINCT p.name) = ?) both_held""",
                Long.class, tenantId.getValue(), permission, second, actor, permission.equals(second) ? 1 : 2);
        return n != null ? n : 0;
    }

    /** Refuses (409 SAME_PERSON) when {@code actor} repeats {@code earlier}'s step and someone else could do it. */
    void require(TenantId tenantId, ApDutyRules.Duty duty, String permission, UUID earlier, UUID actor, String what) { require(tenantId, duty, permission, permission, earlier, actor, what); }

    /** For a step that needs both permissions. */
    void require(TenantId tenantId, ApDutyRules.Duty duty, String permission, String second, UUID earlier, UUID actor, String what) {
        if (earlier == null || actor == null || !earlier.equals(actor)) return;
        long others = otherHolders(tenantId, permission, second, actor);
        String problem = ApDutyRules.problem(duty, earlier, actor, others);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, "SAME_PERSON");
        if (ApDutyRules.soleException(earlier, actor, others)) {
            // logged and written to the audit trail so the owner can show it (itemType is capped at 40 characters)
            sod.recordSoleException(tenantId, actor, permission, "AP_" + duty.name(), null, "duty=" + duty + " " + what);
        }
    }

    /** Active people in the company who hold every one of these permissions. */
    List<UUID> holders(TenantId tenantId, String... permissions) {
        List<String> all = List.of(permissions);
        return jdbc.queryForList("""
                SELECT u.id FROM users u
                  JOIN user_roles ur ON ur.user_id = u.id
                  JOIN role_permissions rp ON rp.role_id = ur.role_id
                  JOIN permissions p ON p.id = rp.permission_id
                 WHERE u.tenant_id = ? AND u.status = 'ACTIVE' AND p.name = ANY (string_to_array(?, ','))
                 GROUP BY u.id HAVING count(DISTINCT p.name) = ?""", UUID.class, tenantId.getValue(), String.join(",", all), all.size());
    }

    // ── Approving a bill, from the bill itself and from the Approvals inbox ─────

    static final String APPROVE = "AP_APPROVE";

    @Override public boolean covers(String module, String entityType) { return "ap".equals(module) && "BILL".equals(entityType); }

    @Override
    public void requireMayApprove(TenantId tenantId, UUID billId, UUID actor, String permission, List<UUID> earlier) {
        if (mayApprove(tenantId, billId, actor, permission, earlier)) recordApprovalException(tenantId, billId, actor);
    }

    void recordApprovalException(TenantId tenantId, UUID billId, UUID actor) {
        sod.recordSoleException(tenantId, actor, APPROVE, "AP_APPROVE_OWN_BILL", billId, "bill=" + billId);
    }

    /** Refuses (409 SAME_PERSON) while somebody else should approve. True: allowed only because nobody else can, which has to be recorded. */
    boolean mayApprove(TenantId tenantId, UUID billId, UUID actor, String permission, List<UUID> earlier) {
        if (actor == null) return false;
        Before before = before(tenantId, billId, earlier);
        if (!before.earlier().contains(actor)) return false;
        ApDutyRules.Allowed allowed = approvers(tenantId, permission, before, actor);
        if (allowed.people().contains(actor)) return true;
        ApDutyRules.Duty duty = earlier.contains(actor) ? ApDutyRules.Duty.SECOND_APPROVAL
                : actor.equals(before.creator()) ? ApDutyRules.Duty.APPROVE_OWN_BILL : ApDutyRules.Duty.APPROVE_CHANGED_BILL;
        throw new HandyFlowException(ApDutyRules.problem(duty, actor, actor, allowed.people().size()), HttpStatus.CONFLICT, "SAME_PERSON");
    }

    /** Who may approve now. {@code actor} counts as holding the permission, also when that comes from somewhere else than a role. */
    ApDutyRules.Allowed approvers(TenantId tenantId, UUID billId, String permission, List<UUID> earlier) { return approvers(tenantId, permission, before(tenantId, billId, earlier), null); }

    private ApDutyRules.Allowed approvers(TenantId tenantId, String permission, Before before, UUID actor) {
        java.util.Set<UUID> holders = new java.util.LinkedHashSet<>(holders(tenantId, permission == null ? APPROVE : permission));
        if (actor != null) holders.add(actor);
        return ApDutyRules.whoMay(holders, before.earlier());
    }

    /** Everybody whose work an approval checks, the oldest first: who captured the bill, who changed it, who approved it so far. */
    private record Before(UUID creator, List<UUID> earlier) {}

    private Before before(TenantId tenantId, UUID billId, List<UUID> earlier) {
        UUID creator = jdbc.query("SELECT created_by FROM ap_bills WHERE id = ? AND tenant_id = ?", rs -> rs.next() ? rs.getObject(1, UUID.class) : null, billId, tenantId.getValue());
        List<UUID> all = new java.util.ArrayList<>();
        if (creator != null) all.add(creator);
        if (settings.strict(tenantId)) all.addAll(events.moneyChangedBy(tenantId, billId));
        all.addAll(earlier);
        return new Before(creator, all);
    }

    // ── Paying ───────────────────────────────────────────────────────────────

    /** Whether the person who confirms a batch must be somebody else than who released it, or also than who made it, is a setting. */
    void requireMayConfirm(TenantId tenantId, UUID madeBy, UUID releasedBy, UUID actor, String batchNumber) {
        if (actor == null) return;
        ApDutyRules.Allowed allowed = confirmers(tenantId, madeBy, releasedBy, actor);
        if (allowed.people().contains(actor)) {
            if (allowed.exception()) sod.recordSoleException(tenantId, actor, "AP_PAY", "AP_CONFIRM_OWN_RELEASE", null, "batch=" + batchNumber);
            return;
        }
        throw new HandyFlowException(ApDutyRules.problem(actor.equals(releasedBy) ? ApDutyRules.Duty.CONFIRM_OWN_RELEASE : ApDutyRules.Duty.CONFIRM_OWN_BATCH, actor, actor, allowed.people().size()),
                HttpStatus.CONFLICT, "SAME_PERSON");
    }

    ApDutyRules.Allowed confirmers(TenantId tenantId, UUID madeBy, UUID releasedBy, UUID actor) {
        java.util.Set<UUID> holders = new java.util.LinkedHashSet<>(holders(tenantId, "AP_PAY"));
        if (actor != null) holders.add(actor);
        boolean strict = settings.strict(tenantId);
        if (!strict || !settings.confirmerIsNotReleaser()) return new ApDutyRules.Allowed(holders, false);
        return ApDutyRules.whoMay(holders, java.util.stream.Stream.of(settings.confirmerIsNotMaker() ? madeBy : null, releasedBy).filter(java.util.Objects::nonNull).toList());
    }
}
