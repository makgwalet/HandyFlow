package za.co.handyflow.platform.pos.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.shared.BusinessException;
import za.co.handyflow.platform.shared.NotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.Map;
import java.util.UUID;

/** POS-7 (B12): a secret for each offline till. Issued once (shown once), kept only as a SHA-256 hash, checked on every upload. */
@Service
@RequiredArgsConstructor
public class PosDeviceSecrets {

    public record Issued(UUID deviceId, String secret) {}

    private final JdbcTemplate jdbc;
    private final AuditTrailFacade trail;

    /** A new secret for a till; any earlier one stops working. Returns it in clear this once. */
    @Transactional
    public Issued issue(TenantId tenantId, UUID deviceId, UUID by) {
        Integer found = jdbc.queryForObject("SELECT COUNT(*) FROM pos_offline_devices WHERE id = ? AND tenant_id = ?", Integer.class, deviceId, tenantId.getValue());
        if (found == null || found == 0) throw new NotFoundException("Till not found");
        Boolean revoked = jdbc.queryForObject("SELECT revoked_at IS NOT NULL FROM pos_offline_devices WHERE id = ? AND tenant_id = ?", Boolean.class, deviceId, tenantId.getValue());
        if (Boolean.TRUE.equals(revoked)) throw new BusinessException("This till is revoked. Register it again first.");
        String secret = PosDeviceSecretRules.newSecret();
        jdbc.update("UPDATE pos_offline_devices SET secret_hash = ?, secret_issued_at = NOW() WHERE id = ? AND tenant_id = ?", PosDeviceSecretRules.hash(secret), deviceId, tenantId.getValue());
        trail.record(tenantId, "POS_OFFLINE_DEVICE_SECRET_ISSUED", "POS_OFFLINE_DEVICE", deviceId, null, Map.of("by", String.valueOf(by)));
        return new Issued(deviceId, secret);
    }

    /** True when the till may upload: it has no secret yet (older tills), or the one sent matches. */
    @Transactional(readOnly = true)
    public boolean accepts(TenantId tenantId, UUID deviceId, String supplied) {
        String stored = jdbc.query("SELECT secret_hash FROM pos_offline_devices WHERE id = ? AND tenant_id = ?",
                rs -> rs.next() ? rs.getString(1) : null, deviceId, tenantId.getValue());
        return PosDeviceSecretRules.matches(stored, supplied);
    }
}
