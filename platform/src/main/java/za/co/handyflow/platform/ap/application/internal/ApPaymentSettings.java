package za.co.handyflow.platform.ap.application.internal;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

/**
 * Whether a company uses the stricter payment checks: bank details must be there, a batch is released before its bank file is taken and before it is confirmed, taking the file needs
 * AP_PAY, whoever changed a bill does not approve it, and a supplier hold stops single payments as well.
 * <p>A company switches them on, and only HandyFlow can switch them off again (docs/ap/PAYMENT_CONTROLS.md): one person must not be able to. From
 * {@code handyflow.ap.payment-checks-from} they are on for everybody.
 */
@Component
public class ApPaymentSettings {

    private final JdbcTemplate jdbc;
    /** Empty: only companies that switched the checks on. */
    private final LocalDate from;
    private final Confirmer confirmer;

    /** From whom the person who confirms a batch as paid must differ. */
    public enum Confirmer { NONE, RELEASER, RELEASER_AND_MAKER }

    /** A date or a word that cannot be read stops the start: guessing could mean that nothing is checked. */
    public ApPaymentSettings(JdbcTemplate jdbc, @Value("${handyflow.ap.payment-checks-from:}") String from, @Value("${handyflow.ap.confirmer-differs-from:NONE}") String confirmer) {
        this.jdbc = jdbc;
        this.from = from == null || from.isBlank() ? null : LocalDate.parse(from.trim());
        this.confirmer = confirmer == null || confirmer.isBlank() ? Confirmer.NONE : Confirmer.valueOf(confirmer.trim().toUpperCase(java.util.Locale.ROOT));
    }

    public boolean strict(TenantId tenantId) { return forEveryone() || switchedOn(tenantId); }

    boolean switchedOn(TenantId tenantId) {
        return Boolean.TRUE.equals(jdbc.query("SELECT strict FROM ap_payment_check_changes WHERE tenant_id = ? ORDER BY changed_at DESC LIMIT 1", rs -> rs.next() && rs.getBoolean(1), tenantId.getValue()));
    }

    boolean forEveryone() { return forEveryone(LocalDate.now(ZoneId.of("Africa/Johannesburg"))); }
    boolean forEveryone(LocalDate today) { return from != null && !today.isBefore(from); }

    boolean confirmerIsNotReleaser() { return confirmer != Confirmer.NONE; }
    boolean confirmerIsNotMaker()    { return confirmer == Confirmer.RELEASER_AND_MAKER; }

    void switchOn(TenantId tenantId, UUID by) {
        jdbc.update("INSERT INTO ap_payment_check_changes (tenant_id, strict, changed_by) VALUES (?, TRUE, ?)", tenantId.getValue(), by);
    }
}
