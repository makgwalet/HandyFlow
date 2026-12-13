package za.co.handyflow.platform.projects.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.projects.domain.model.ChangeOrder;
import za.co.handyflow.platform.projects.domain.model.Project;
import za.co.handyflow.platform.projects.domain.repository.ChangeOrderRepository;
import za.co.handyflow.platform.projects.domain.repository.ProjectRepository;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Submitted change orders waiting for an approver, across the projects the person can see. It only lists them: approving
 * stays inside the project, where the cost and schedule effect is shown first.
 */
@Service
@RequiredArgsConstructor
public class PendingChangeApprovalService {

    public record Pending(UUID id, UUID projectId, String projectName, String changeNumber, String title, Instant submittedAt, int scheduleImpact,
                          BigDecimal price, boolean submittedByYou) {}

    private final ChangeOrderRepository changeOrders;
    private final ProjectRepository projects;
    private final ProjectAccessGuard access;

    @Transactional(readOnly = true)
    public List<Pending> forApprover(TenantId tenant, UUID userId) {
        List<ChangeOrder> waiting = changeOrders.findPendingApproval(tenant.getValue());
        if (waiting.isEmpty()) return List.of();
        UUID memberUser = access.memberScopeUserId();
        Map<UUID, Project> visible = (memberUser != null ? projects.findActiveForMember(tenant.getValue(), memberUser, Pageable.unpaged())
                : projects.findActive(tenant.getValue(), Pageable.unpaged())).getContent().stream().collect(Collectors.toMap(Project::getId, p -> p, (a, b) -> a));
        boolean cost = access.mayViewCost();
        List<Pending> out = new ArrayList<>();
        for (ChangeOrder co : waiting) {
            Project p = visible.get(co.getProjectId());
            if (p == null) continue;
            out.add(new Pending(co.getId(), p.getId(), p.getProjectNumber() + " " + p.getName(), co.getChangeNumber(), co.getTitle(), co.getSubmittedAt(),
                    co.getScheduleImpact(), PendingChangeApprovalRules.visiblePrice(co.effectivePrice(), cost),
                    PendingChangeApprovalRules.submittedByYou(co.getSubmittedBy(), userId)));
        }
        return out;
    }
}
