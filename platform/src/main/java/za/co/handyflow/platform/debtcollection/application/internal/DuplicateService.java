package za.co.handyflow.platform.debtcollection.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

/** Lists open cases that may be the same debtor. Read-only: it never merges or changes a case. */
@Service
@RequiredArgsConstructor
public class DuplicateService {

    static final int MAX_GROUPS = 200;

    private final JdbcTemplate jdbc;

    public record Overview(List<DuplicateRules.Group> groups, int totalGroups, boolean truncated) {}

    @Transactional(readOnly = true)
    public Overview possibleDuplicates(TenantId tenantId) {
        List<DuplicateRules.Case> cases = jdbc.query(
                "SELECT id, case_number, customer_id, debtor_name, debtor_email, debtor_phone, status, total_outstanding FROM debtcollection_cases "
                        + "WHERE tenant_id = ? AND deleted_at IS NULL AND status <> 'CLOSED'",
                (rs, i) -> new DuplicateRules.Case(rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class), rs.getString(4),
                        rs.getString(5), rs.getString(6), rs.getString(7), rs.getBigDecimal(8)), tenantId.getValue());
        List<DuplicateRules.Group> all = DuplicateRules.find(cases);
        return new Overview(all.stream().limit(MAX_GROUPS).toList(), all.size(), all.size() > MAX_GROUPS);
    }
}
