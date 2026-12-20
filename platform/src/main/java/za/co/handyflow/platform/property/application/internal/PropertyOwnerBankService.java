package za.co.handyflow.platform.property.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.property.domain.model.OwnerBankRules;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.SeparationOfDutiesChecker;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.EncryptedValue;
import za.co.handyflow.platform.shared.FieldEncryptionService;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Where an owner is paid (PR-26). New or changed bank details wait for a second person (the platform's separation-of-duties rule, with its
 * sole-operator exception), and after a change payouts wait 24 hours. Details already on file when this was added are left as they are.
 */
@Service
@RequiredArgsConstructor
public class PropertyOwnerBankService {

    public record Row(UUID ownerId, String owner, String bankName, String branchCode, String accountLast4, OffsetDateTime holdUntil, Pending pending) {}
    public record Pending(UUID id, String bankName, String branchCode, String accountLast4, boolean newAccount, OffsetDateTime requestedAt, UUID requestedBy) {}

    private final JdbcTemplate jdbc;
    private final FieldEncryptionService encryption;
    private final SeparationOfDutiesChecker separation;

    /** Owners with bank details or a waiting change. */
    @Transactional(readOnly = true)
    public List<Row> status(TenantId t) {
        List<Map<String, Object>> owners = jdbc.queryForList("SELECT id, name, bank_name, branch_code, account_number, payout_hold_until FROM property_owners WHERE tenant_id = ? AND active ORDER BY name", t.getValue());
        List<Row> out = new java.util.ArrayList<>();
        for (Map<String, Object> o : owners) {
            UUID id = (UUID) o.get("id");
            List<Pending> p = jdbc.query("SELECT id, bank_name, branch_code, account_number, requested_at, requested_by FROM property_owner_bank_changes WHERE owner_id = ? AND status = 'PENDING'",
                    (rs, i) -> new Pending(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4) == null ? null : last4(rs.getString(4)), rs.getString(4) != null,
                            rs.getObject(5, OffsetDateTime.class), rs.getObject(6, UUID.class)), id);
            String acct = (String) o.get("account_number");
            if (acct == null && p.isEmpty()) continue;
            out.add(new Row(id, (String) o.get("name"), (String) o.get("bank_name"), (String) o.get("branch_code"), acct == null ? null : last4(acct),
                    o.get("payout_hold_until") == null ? null : ((java.sql.Timestamp) o.get("payout_hold_until")).toInstant().atOffset(java.time.ZoneOffset.UTC), p.isEmpty() ? null : p.get(0)));
        }
        return out;
    }

    /** Asks for new or changed details. An earlier waiting request for the same owner is replaced. */
    @Transactional
    public void request(TenantId t, UUID ownerId, String bankName, String branchCode, String accountPlain, UUID user) {
        if (jdbc.queryForObject("SELECT count(*) FROM property_owners WHERE id = ? AND tenant_id = ?", Integer.class, ownerId, t.getValue()) == 0) throw new ResourceNotFoundException("Owner", ownerId.toString());
        jdbc.update("UPDATE property_owner_bank_changes SET status = 'REJECTED', decided_at = now(), decision_note = 'Replaced by a newer request' WHERE owner_id = ? AND status = 'PENDING'", ownerId);
        String acct = accountPlain == null || accountPlain.isBlank() ? null : EncryptedValue.wrap(encryption.encrypt(accountPlain.trim()));
        jdbc.update("INSERT INTO property_owner_bank_changes (id, tenant_id, owner_id, bank_name, branch_code, account_number, requested_by) VALUES (?, ?, ?, ?, ?, ?, ?)",
                UUID.randomUUID(), t.getValue(), ownerId, blank(bankName), blank(branchCode), acct, user);
    }

    @Transactional
    public List<Row> decide(TenantId t, UUID changeId, boolean approve, String note, UUID user) {
        List<Map<String, Object>> r = jdbc.queryForList("SELECT * FROM property_owner_bank_changes WHERE id = ? AND tenant_id = ? FOR UPDATE", changeId, t.getValue());
        if (r.isEmpty()) throw new ResourceNotFoundException("Bank change", changeId.toString());
        Map<String, Object> c = r.get(0);
        if (!"PENDING".equals(c.get("status"))) throw new HandyFlowException("That request has already been decided.", HttpStatus.CONFLICT, "BANK_DECIDED");
        UUID owner = (UUID) c.get("owner_id");
        if (approve) {
            separation.require(t, "PROPERTY_APPROVE", (UUID) c.get("requested_by"), user, "You cannot approve bank details you entered yourself", "PROPERTY_OWNER_BANK", changeId, "Owner bank details");
            String before = jdbc.queryForObject("SELECT account_number FROM property_owners WHERE id = ?", String.class, owner);
            OffsetDateTime hold = OwnerBankRules.holdUntil(OffsetDateTime.now(), before != null);
            jdbc.update("UPDATE property_owners SET bank_name = ?, branch_code = ?, account_number = COALESCE(?, account_number), payout_hold_until = ? WHERE id = ? AND tenant_id = ?",
                    c.get("bank_name"), c.get("branch_code"), c.get("account_number"), hold == null ? null : java.sql.Timestamp.from(hold.toInstant()), owner, t.getValue());
        }
        jdbc.update("UPDATE property_owner_bank_changes SET status = ?, decided_by = ?, decided_at = now(), decision_note = ? WHERE id = ?", approve ? "APPROVED" : "REJECTED", user, blank(note), changeId);
        return status(t);
    }

    /** Stops a payout while a change is waiting or the cooling-off has not ended. */
    @Transactional(readOnly = true)
    public void requirePayable(TenantId t, UUID ownerId) {
        List<Map<String, Object>> o = jdbc.queryForList("SELECT account_number, payout_hold_until FROM property_owners WHERE id = ? AND tenant_id = ?", ownerId, t.getValue());
        if (o.isEmpty()) return;
        boolean waiting = jdbc.queryForObject("SELECT count(*) FROM property_owner_bank_changes WHERE owner_id = ? AND status = 'PENDING'", Integer.class, ownerId) > 0;
        Object hold = o.get(0).get("payout_hold_until");
        String problem = OwnerBankRules.payoutProblem(o.get(0).get("account_number") != null, waiting,
                hold == null ? null : ((java.sql.Timestamp) hold).toInstant().atOffset(java.time.ZoneOffset.UTC), OffsetDateTime.now());
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, "OWNER_BANK_HOLD");
    }

    private String last4(String stored) {
        String a = EncryptedValue.isEncrypted(stored) ? encryption.decrypt(EncryptedValue.unwrap(stored)) : stored;
        return a.length() <= 4 ? a : a.substring(a.length() - 4);
    }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
