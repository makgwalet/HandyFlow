package za.co.handyflow.platform.pos.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** POS-6: the optional extra ledger account codes (card, EFT, paid-outs, cash drops), and the per-shift sums the journals need. */
@Service
@RequiredArgsConstructor
public class PosLedgerCodesService {

    public record Codes(String card, String eft, String paidOut, String drop) {
        public static final Codes NONE = new Codes(null, null, null, null);
    }

    private final JdbcTemplate jdbc;
    private final PosSettingsService settings;
    private final PosSettingsAuditLog auditLog;

    @Transactional(readOnly = true)
    public Codes get(TenantId t) {
        return jdbc.query("SELECT gl_card_account_code, gl_eft_account_code, gl_paid_out_account_code, gl_drop_account_code FROM pos_settings WHERE tenant_id = ?",
                rs -> rs.next() ? new Codes(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4)) : Codes.NONE, t.getValue());
    }

    @Transactional
    public Codes update(TenantId t, Codes req) {
        Codes next = new Codes(clean(req.card()), clean(req.eft()), clean(req.paidOut()), clean(req.drop()));
        for (String c : new String[]{next.card(), next.eft(), next.paidOut(), next.drop()}) {
            String p = PosCashMovesRules.codeProblem(c);
            if (p != null) throw new HandyFlowException(p, HttpStatus.BAD_REQUEST, "POS_GL_CODE_INVALID");
        }
        settings.ensureRow(t);
        Codes before = get(t);
        jdbc.update("UPDATE pos_settings SET gl_card_account_code = ?, gl_eft_account_code = ?, gl_paid_out_account_code = ?, gl_drop_account_code = ?, updated_at = NOW() WHERE tenant_id = ?",
                next.card(), next.eft(), next.paidOut(), next.drop(), t.getValue());
        List<PosSetupRules.Change> changes = new ArrayList<>();
        if (!Objects.equals(before.card(), next.card()))       changes.add(new PosSetupRules.Change("glCardAccountCode", before.card(), next.card()));
        if (!Objects.equals(before.eft(), next.eft()))         changes.add(new PosSetupRules.Change("glEftAccountCode", before.eft(), next.eft()));
        if (!Objects.equals(before.paidOut(), next.paidOut())) changes.add(new PosSetupRules.Change("glPaidOutAccountCode", before.paidOut(), next.paidOut()));
        if (!Objects.equals(before.drop(), next.drop()))       changes.add(new PosSetupRules.Change("glDropAccountCode", before.drop(), next.drop()));
        auditLog.record(t, changes, "SETTINGS");
        return next;
    }

    private static String clean(String c) { return c == null || c.isBlank() ? null : c.trim(); }

    /**
     * Net takings by payment method for one shift, the same rows the shift journal totals: sales (and, when refunds are netted, the sales since
     * refunded) less refund rows. Keys are the payment methods; a split or voucher sale shows under its own name and stays in cash.
     */
    @Transactional(readOnly = true)
    public Map<String, BigDecimal> tenderNet(UUID sessionId, boolean netRefunds) {
        Map<String, BigDecimal> out = new HashMap<>();
        String saleStatus = netRefunds ? "('COMPLETED','REFUNDED')" : "('COMPLETED')";
        jdbc.query("SELECT payment_method, SUM(CASE WHEN original_transaction_id IS NULL THEN total_amount ELSE -total_amount END) FROM pos_transactions "
                        + "WHERE cash_session_id = ? AND ((original_transaction_id IS NULL AND status IN " + saleStatus + ") "
                        + "OR (? AND original_transaction_id IS NOT NULL AND status = 'COMPLETED')) GROUP BY payment_method",
                rs -> { out.put(rs.getString(1), rs.getBigDecimal(2)); }, sessionId, netRefunds);
        return out;
    }

    /** Paid-out and drop totals for a shift (PAID_IN is not a ledger event here). */
    @Transactional(readOnly = true)
    public Map<String, BigDecimal> movementTotals(UUID sessionId) {
        Map<String, BigDecimal> out = new HashMap<>();
        jdbc.query("SELECT movement_type, SUM(amount) FROM pos_cash_movements WHERE session_id = ? AND movement_type IN ('PAID_OUT','DROP') AND COALESCE(reason,'') NOT LIKE 'Layby %' GROUP BY movement_type",
                rs -> { out.put(rs.getString(1), rs.getBigDecimal(2)); }, sessionId);
        return out;
    }
}
