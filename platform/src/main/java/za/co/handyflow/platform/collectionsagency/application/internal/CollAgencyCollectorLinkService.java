package za.co.handyflow.platform.collectionsagency.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.UUID;

/** Links a collector profile to the signed-in user, so "My work" can show that person's accounts. One user, one active collector profile. */
@Service
@RequiredArgsConstructor
public class CollAgencyCollectorLinkService {

    private final JdbcTemplate jdbc;

    @Transactional
    public void linkToUser(TenantId tenantId, UUID collectorId, UUID userId) {
        if (userId == null) throw new HandyFlowException("Your user could not be identified.", HttpStatus.BAD_REQUEST, "USER_UNKNOWN");
        Integer exists = jdbc.queryForObject("SELECT count(*) FROM collagency_collectors WHERE tenant_id = ? AND id = ? AND deleted_at IS NULL", Integer.class, tenantId.getValue(), collectorId);
        if (exists == null || exists == 0) throw new ResourceNotFoundException("Collector", collectorId.toString());
        Integer other = jdbc.queryForObject("SELECT count(*) FROM collagency_collectors WHERE tenant_id = ? AND user_id = ? AND id <> ? AND deleted_at IS NULL AND active = TRUE",
                Integer.class, tenantId.getValue(), userId, collectorId);
        if (other != null && other > 0) throw new HandyFlowException("You are already linked to another collector profile. Unlink that one first.", HttpStatus.CONFLICT, "COLLECTOR_ALREADY_LINKED");
        jdbc.update("UPDATE collagency_collectors SET user_id = ?, updated_at = now() WHERE tenant_id = ? AND id = ?", userId, tenantId.getValue(), collectorId);
    }

    @Transactional
    public void unlink(TenantId tenantId, UUID collectorId) {
        int n = jdbc.update("UPDATE collagency_collectors SET user_id = NULL, updated_at = now() WHERE tenant_id = ? AND id = ? AND deleted_at IS NULL", tenantId.getValue(), collectorId);
        if (n == 0) throw new ResourceNotFoundException("Collector", collectorId.toString());
    }
}
