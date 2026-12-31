package za.co.handyflow.platform.admin.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.admin.PlatformStaffFacade;
import za.co.handyflow.platform.shared.EntitlementChanges;
import za.co.handyflow.platform.shared.HandyFlowException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The monthly price of a module in the catalogue. One person proposes it and another approves it; until then nothing changes. There is no exception for a platform
 * with one owner: add a second person first ({@link AdminStaff}). Tier prices have the same rule in {@link ModuleTierService}, and the database refuses both.
 */
@Service
@RequiredArgsConstructor
public class PriceProposals {

    private final JdbcTemplate jdbc;
    private final PlatformStaffFacade staff;

    /** @param note why; may be empty */
    @Transactional
    public UUID propose(UUID me, String email, String module, BigDecimal price, String note) {
        List<BigDecimal> now = jdbc.queryForList("SELECT monthly_price FROM module_catalogue WHERE key = ?", BigDecimal.class, module);
        if (now.isEmpty()) throw refuse(HttpStatus.NOT_FOUND, "NOT_FOUND", "Module not found: " + module);
        if (price == null || price.signum() < 0) throw refuse(HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED", "The price cannot be negative.");
        if (price.signum() == 0) mayBeFree(module);
        if (now.get(0) != null && price.compareTo(now.get(0)) == 0) throw refuse(HttpStatus.CONFLICT, "SAME_PRICE", "That is the price already.");
        return insert(me, email, module, now.get(0), price, note);
    }

    /** The database refuses it too (ck_module_price_or_reason). */
    private void mayBeFree(String module) {
        if (!jdbc.queryForList("SELECT 1 FROM module_catalogue WHERE key = ? AND kind = 'SOLD' AND active AND is_active AND free_reason IS NULL", Integer.class, module).isEmpty())
            throw refuse(HttpStatus.UNPROCESSABLE_ENTITY, "PRICE_REQUIRED", "A module that is offered needs a price above R0. Hide it first, or have it recorded as free on purpose.");
    }

    /** The first price of a new module. The module is not offered until somebody else has approved it. */
    @Transactional
    public UUID proposeFirst(UUID me, String email, String module, BigDecimal price) { return insert(me, email, module, null, price, "First price"); }

    private UUID insert(UUID me, String email, String module, BigDecimal old, BigDecimal price, String note) {
        UUID id = UUID.randomUUID();
        try {
            jdbc.update("INSERT INTO module_price_proposals (id, module_key, old_price, new_price, note, proposed_by, proposed_email) VALUES (?, ?, ?, ?, ?, ?, ?)", id, module, old, price,
                    note == null || note.isBlank() ? null : note.strip().substring(0, Math.min(300, note.strip().length())), me, email);
        } catch (DuplicateKeyException e) {
            throw refuse(HttpStatus.CONFLICT, "PRICE_WAITING", "A new price for this module is waiting for a decision already.");
        }
        staff.audit(me, email, "MODULE_PRICE_PROPOSED", "MODULE", module, module, details(old, price));
        staff.tell("PRICE_APPROVAL", "A new price for " + module + " waits for a second person", email + " proposes R" + price + (old == null ? "" : ", now R" + old) + ".", null);
        return id;
    }

    @Transactional
    public void approve(UUID me, String email, UUID id) {
        Map<String, Object> p = waiting(id);
        if (me.equals(p.get("proposed_by"))) throw refuse(HttpStatus.FORBIDDEN, "SECOND_PERSON", "Someone else must approve a price that you proposed.");
        String module = (String) p.get("module_key");
        if (((BigDecimal) p.get("new_price")).signum() == 0) mayBeFree(module);
        decide(me, email, id, "APPROVED");
        jdbc.update("UPDATE module_catalogue SET monthly_price = ?, is_active = (is_active OR ?) WHERE key = ?", p.get("new_price"), p.get("old_price") == null, module);
        EntitlementChanges.everyone();   // a module at R0 does not earn the free core
        staff.audit(me, email, "MODULE_PRICE_APPROVED", "MODULE", module, module, details((BigDecimal) p.get("old_price"), (BigDecimal) p.get("new_price")));
    }

    /** Refused by another person, or withdrawn by the one who proposed it. */
    @Transactional
    public void refuse(UUID me, String email, UUID id) {
        Map<String, Object> p = waiting(id);
        String state = me.equals(p.get("proposed_by")) ? "WITHDRAWN" : "REFUSED";
        decide(me, email, id, state);
        staff.audit(me, email, "MODULE_PRICE_" + state, "MODULE", (String) p.get("module_key"), (String) p.get("module_key"), Map.of("price", String.valueOf(p.get("new_price"))));
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> latest() {
        return jdbc.queryForList("SELECT id, module_key, old_price, new_price, note, proposed_by, proposed_email, proposed_at, state, decided_email, decided_at FROM module_price_proposals ORDER BY (state = 'WAITING') DESC, proposed_at DESC LIMIT 100");
    }

    private Map<String, Object> waiting(UUID id) {
        return jdbc.queryForList("SELECT * FROM module_price_proposals WHERE id = ? AND state = 'WAITING' FOR UPDATE", id).stream().findFirst()
                .orElseThrow(() -> refuse(HttpStatus.CONFLICT, "PRICE_NOT_PENDING", "This price is not waiting for a decision."));
    }

    private void decide(UUID me, String email, UUID id, String state) {
        jdbc.update("UPDATE module_price_proposals SET state = ?, decided_by = ?, decided_email = ?, decided_at = now() WHERE id = ?", state, me, email, id);
    }

    private static Map<String, Object> details(BigDecimal old, BigDecimal price) { return Map.of("oldPrice", old == null ? "none" : old.toPlainString(), "newPrice", price.toPlainString()); }

    private static HandyFlowException refuse(HttpStatus status, String code, String message) { return new HandyFlowException(message, status, code); }
}
