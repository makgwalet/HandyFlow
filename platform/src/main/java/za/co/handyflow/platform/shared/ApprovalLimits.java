package za.co.handyflow.platform.shared;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Up to which amount a person may approve: the limit on the role that gives the right. With the right from several roles the highest counts, and a role without a limit has none. */
@Component
@RequiredArgsConstructor
public class ApprovalLimits {

    private final JdbcTemplate jdbc;

    /** Null when there is no limit. Zero for someone who does not hold the right. */
    public BigDecimal of(TenantId tenant, UUID person, String permission) {
        List<BigDecimal> limits = jdbc.query("""
                SELECT a.approval_limit FROM role_assignments a
                 WHERE a.tenant_id = ? AND a.membership_id = ? AND a.revoked_at IS NULL AND a.starts_at <= now() AND (a.ends_at IS NULL OR a.ends_at > now())
                   AND EXISTS (SELECT 1 FROM role_permissions rp JOIN permissions p ON p.id = rp.permission_id WHERE rp.role_id = a.role_id AND p.name = ?)""",
                (rs, i) -> rs.getBigDecimal(1), tenant.getValue(), person, permission);
        BigDecimal most = BigDecimal.ZERO;
        for (BigDecimal l : limits) { if (l == null) return null; most = most.max(l); }
        return most;
    }

    public void require(TenantId tenant, UUID person, String permission, BigDecimal amount) {
        BigDecimal limit = of(tenant, person, permission);
        if (limit != null && amount != null && amount.compareTo(limit) > 0)
            throw new HandyFlowException("This is R " + String.format(Locale.US, "%,.2f", amount) + ", and you may approve up to R " + String.format(Locale.US, "%,.2f", limit) + ". Somebody with a higher limit has to do it.",
                    HttpStatus.FORBIDDEN, "ABOVE_APPROVAL_LIMIT");
    }
}
