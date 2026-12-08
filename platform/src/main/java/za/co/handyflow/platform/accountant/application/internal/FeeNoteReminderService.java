package za.co.handyflow.platform.accountant.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;

/** Payment reminders to clients for overdue fee notes. A practice switches them on; they are off by default. */
@Slf4j
@Service
@RequiredArgsConstructor
public class FeeNoteReminderService {

    private final JdbcTemplate jdbc;
    private final AccountantMailer mailer;

    @Transactional(readOnly = true)
    public boolean isOn(TenantId tenantId) {
        return Boolean.TRUE.equals(jdbc.query("SELECT payment_reminders FROM acc_billing_settings WHERE tenant_id = ?",
                (rs, i) -> rs.getBoolean(1), tenantId.getValue()).stream().findFirst().orElse(false));
    }

    @Transactional
    public void set(TenantId tenantId, boolean on) {
        jdbc.update("""
                INSERT INTO acc_billing_settings (tenant_id, payment_reminders) VALUES (?, ?)
                ON CONFLICT (tenant_id) DO UPDATE SET payment_reminders = EXCLUDED.payment_reminders""", tenantId.getValue(), on);
    }

    /** One pass over every practice that has reminders on. Each fee note is isolated so one bad row stops nothing else. */
    public int run(LocalDate today, Set<UUID> quietClients) {
        record Row(UUID id, UUID tenant, UUID client, String number, LocalDate due, BigDecimal balance, String email, String name) {}
        List<Row> rows = jdbc.query("""
                SELECT f.id, f.tenant_id, f.client_id, f.invoice_number, f.due_date,
                       GREATEST(f.total - f.credited_amount - f.amount_paid, 0), c.contact_email, c.trading_name
                  FROM acc_fee_notes f
                  JOIN acc_clients c ON c.id = f.client_id AND c.tenant_id = f.tenant_id
                  JOIN acc_billing_settings b ON b.tenant_id = f.tenant_id AND b.payment_reminders
                 WHERE f.status IN ('SENT', 'PARTIAL', 'OVERDUE') AND f.due_date < ? AND f.due_date >= ?
                   AND c.deleted_at IS NULL AND c.active""",
                (rs, i) -> new Row(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class), rs.getString(4),
                        rs.getDate(5).toLocalDate(), rs.getBigDecimal(6), rs.getString(7), rs.getString(8)),
                Date.valueOf(today.minusDays(6)), Date.valueOf(today.minusDays(DunningRules.MAX_DAYS)));
        int sent = 0;
        for (Row r : rows) {
            try {
                if (quietClients.contains(r.client()) || r.balance().signum() == 0 || r.email() == null || r.email().isBlank()) continue;
                long days = ChronoUnit.DAYS.between(r.due(), today);
                Set<Integer> done = new HashSet<>(jdbc.queryForList("SELECT stage FROM acc_fee_note_reminders WHERE fee_note_id = ?", Integer.class, r.id()));
                int stage = DunningRules.stage(days, done);
                if (stage == 0) continue;
                TenantId t = TenantId.of(r.tenant());
                boolean ok = mailer.send(t, r.email(), "Payment reminder: " + r.number() + " from " + mailer.firmName(t),
                        ClientEmailContent.feeNoteOverdue(r.name(), r.number(), r.balance(), r.due(), days, stage), List.of());
                if (!ok) continue;
                jdbc.update("INSERT INTO acc_fee_note_reminders (fee_note_id, tenant_id, stage) VALUES (?, ?, ?) ON CONFLICT DO NOTHING", r.id(), r.tenant(), stage);
                sent++;
            } catch (Exception e) {
                log.warn("Payment reminder for fee note {} failed: {}", r.id(), e.toString());
            }
        }
        return sent;
    }
}
