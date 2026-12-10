package za.co.handyflow.platform.auditpractice.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

/**
 * Slows down guessing of link codes. Failures are recorded in their own transaction so they survive the request being rolled back
 * when the code is refused. Once a tenant has too many recent failures, even a correct code is refused until the window passes.
 */
@Service("auditPracticeCodeAttemptGuard")
@RequiredArgsConstructor
public class CodeAttemptGuard {

    public static final String FIRM_REDEEM = "FIRM_REDEEM";
    public static final String BUSINESS_ACCEPT = "BUSINESS_ACCEPT";

    private final JdbcTemplate jdbc;

    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public void check(TenantId tenant, String kind) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM ap_code_attempts WHERE tenant_id = ? AND kind = ? AND attempted_at > now() - make_interval(mins => ?)",
                Integer.class, tenant.getValue(), kind, CodeAttemptRules.WINDOW_MINUTES);
        if (CodeAttemptRules.blocked(n == null ? 0 : n)) throw new HandyFlowException(CodeAttemptRules.message(), HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_ATTEMPTS");
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void failed(TenantId tenant, String kind) {
        jdbc.update("INSERT INTO ap_code_attempts (tenant_id, kind) VALUES (?, ?)", tenant.getValue(), kind);
        // Old rows are of no use; keep the table small.
        jdbc.update("DELETE FROM ap_code_attempts WHERE tenant_id = ? AND attempted_at < now() - interval '1 day'", tenant.getValue());
    }
}
