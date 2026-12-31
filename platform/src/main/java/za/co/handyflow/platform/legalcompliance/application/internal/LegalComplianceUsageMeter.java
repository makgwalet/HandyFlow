package za.co.handyflow.platform.legalcompliance.application.internal;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.SqlUsageMeter;

/** An active legal entity of the company. Dormant, dissolved and sold ones do not count. */
@Component
class LegalComplianceUsageMeter extends SqlUsageMeter {

    LegalComplianceUsageMeter(JdbcTemplate jdbc) {
        super(jdbc, "legalcompliance", "legal entity", "legal entities", false, """
                SELECT id FROM legal_entities WHERE tenant_id = :tenant AND status = 'ACTIVE' AND created_at < :to
                """);
    }
}
