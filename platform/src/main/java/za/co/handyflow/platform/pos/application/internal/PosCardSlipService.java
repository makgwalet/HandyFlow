package za.co.handyflow.platform.pos.application.internal;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.pos.dto.PosCardDtos.SlipView;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * G8: the numbered till slip for a gift card sale. {@link #issue} runs inside the sale's transaction: it takes the next number in the tenant's own series
 * (an atomic upsert, so two sales never share one and a rolled-back sale does not leave a hole that matters) and stores what the slip shows. {@link #print}
 * returns the slip and counts the print; from the second print it says REPRINT. Plain SQL, like the stored receipts.
 */
@Service
public class PosCardSlipService {

    private final JdbcTemplate jdbc;
    private final PosService posService;
    private final AuditTrailFacade trail;

    public PosCardSlipService(JdbcTemplate jdbc, PosService posService, AuditTrailFacade trail) {
        this.jdbc = jdbc; this.posService = posService; this.trail = trail;
    }

    /** Makes the slip for a card sale once; asking again for the same card returns the existing number. */
    @Transactional
    public String issue(TenantId tenantId, UUID cardId, UUID userId, String userName, String method, BigDecimal amount, BigDecimal tendered, BigDecimal change, String reference) {
        List<String> existing = jdbc.queryForList("SELECT slip_number FROM pos_card_slips WHERE tenant_id = ? AND card_id = ?", String.class, tenantId.getValue(), cardId);
        if (!existing.isEmpty()) return existing.get(0);
        Long n = jdbc.queryForObject("INSERT INTO pos_card_slip_counters (tenant_id, last_number) VALUES (?, 1) "
                + "ON CONFLICT (tenant_id) DO UPDATE SET last_number = pos_card_slip_counters.last_number + 1 RETURNING last_number", Long.class, tenantId.getValue());
        String number = PosCardSlipRules.number(n);
        jdbc.update("INSERT INTO pos_card_slips (tenant_id, card_id, slip_number, cashier_id, cashier_name, payment_method, amount, amount_tendered, change_given, reference) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                tenantId.getValue(), cardId, number, userId, userName, method, amount, tendered, change, reference == null || reference.isBlank() ? null : reference.trim());
        return number;
    }

    /** The slip number for a card, or null when it has none (a card not made by a sale). */
    @Transactional(readOnly = true)
    public String numberFor(TenantId tenantId, UUID cardId) {
        List<String> r = jdbc.queryForList("SELECT slip_number FROM pos_card_slips WHERE tenant_id = ? AND card_id = ?", String.class, tenantId.getValue(), cardId);
        return r.isEmpty() ? null : r.get(0);
    }

    /** The slip, ready to print. Each call counts as a print and is audited; the second and later say REPRINT. */
    @Transactional
    public SlipView print(TenantId tenantId, UUID cardId, UUID userId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "UPDATE pos_card_slips SET print_count = print_count + 1, last_printed_at = now(), last_printed_by = ? WHERE tenant_id = ? AND card_id = ? "
                        + "RETURNING slip_number, issued_at, cashier_name, payment_method, amount, amount_tendered, change_given, reference, print_count",
                userId, tenantId.getValue(), cardId);
        if (rows.isEmpty()) throw new HandyFlowException("This card has no slip. Only a card made by a sale has one", HttpStatus.NOT_FOUND, "CARD_SLIP_NOT_FOUND");
        Map<String, Object> r = rows.get(0);
        String lastFour = jdbc.queryForObject("SELECT last_four FROM pos_cards WHERE tenant_id = ? AND id = ?", String.class, tenantId.getValue(), cardId);
        String[] head = posService.businessHeader(tenantId);
        int count = ((Number) r.get("print_count")).intValue();
        String number = (String) r.get("slip_number");
        String html = PosCardSlipRules.html(head[0], head[1], head[2], number, ((Timestamp) r.get("issued_at")).toInstant(), (String) r.get("cashier_name"),
                PosCardRules.mask(lastFour), (BigDecimal) r.get("amount"), (String) r.get("payment_method"), (BigDecimal) r.get("amount_tendered"),
                (BigDecimal) r.get("change_given"), (String) r.get("reference"), count);
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("slip", number); after.put("printCount", count);
        trail.record(tenantId, count > 1 ? "POS_CARD_SLIP_REPRINT" : "POS_CARD_SLIP_ISSUED", "POS_CARD", cardId, null, after);
        return new SlipView(number, count, html);
    }
}
