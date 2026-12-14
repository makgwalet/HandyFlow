package za.co.handyflow.platform.projects.application.internal;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.projects.ProjectCosting;
import za.co.handyflow.platform.projects.application.ProjectCostFacade;
import za.co.handyflow.platform.projects.domain.enums.ProjectStatus;
import za.co.handyflow.platform.projects.domain.model.Project;
import za.co.handyflow.platform.projects.domain.model.ProjectBudgetLine;
import za.co.handyflow.platform.projects.domain.repository.ProjectBudgetLineRepository;
import za.co.handyflow.platform.projects.domain.repository.ProjectRepository;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ProjectCostingImpl implements ProjectCosting {

    /** Projects that can still take cost: everything before CLOSED, and not CANCELLED. */
    static final Set<ProjectStatus> TAKES_COST = EnumSet.of(ProjectStatus.PLANNING, ProjectStatus.PROPOSED, ProjectStatus.APPROVED,
            ProjectStatus.ACTIVE, ProjectStatus.ON_HOLD, ProjectStatus.COMPLETED);

    private final ProjectRepository projects;
    private final ProjectBudgetLineRepository lines;
    private final ProjectAccessGuard guard;
    private final ProjectCostFacade facade;

    @PersistenceContext
    private EntityManager em;

    @Override
    @Transactional(readOnly = true)
    public void requireCostAllowed(TenantId tenantId, UUID projectId, UUID budgetLineId) {
        if (projectId == null || budgetLineId == null)
            throw new HandyFlowException("Choose both the project and its budget line", HttpStatus.BAD_REQUEST, "PROJECT_AND_LINE_REQUIRED");
        guard.requireView(tenantId.getValue(), projectId);
        Project p = projects.findByTenantAndId(tenantId.getValue(), projectId)
                .orElseThrow(() -> new HandyFlowException("Project not found", HttpStatus.NOT_FOUND, "NOT_FOUND"));
        if (!TAKES_COST.contains(p.getStatus()))
            throw new HandyFlowException("Project " + p.getProjectNumber() + " is " + p.getStatus().name().toLowerCase()
                    + " and cannot take more cost", HttpStatus.CONFLICT, "PROJECT_CLOSED");
        lines.findByTenantAndId(tenantId.getValue(), budgetLineId).filter(l -> projectId.equals(l.getProjectId()))
                .orElseThrow(() -> new HandyFlowException("That budget line is not on this project", HttpStatus.BAD_REQUEST, "LINE_NOT_ON_PROJECT"));
    }

    @Override
    public void postActual(TenantId tenantId, UUID projectId, UUID budgetLineId, BigDecimal amountExVat, String sourceType, String sourceRef,
                           String description, LocalDate date, String idempotencyKey, UUID actorId, String actorName) {
        facade.postActual(tenantId, projectId, budgetLineId, amountExVat, sourceType, sourceRef, description, date,
                idempotencyKey, actorId, actorName);
    }

    @Override
    public void commit(TenantId tenantId, UUID projectId, UUID budgetLineId, BigDecimal amountExVat, String sourceType, String sourceRef,
                       String description, LocalDate date, String idempotencyKey, UUID actorId, String actorName) {
        facade.commit(tenantId, projectId, budgetLineId, amountExVat, sourceType, sourceRef, description, date,
                idempotencyKey, actorId, actorName);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Target> targets(TenantId tenantId) {
        List<Project> live = em.createQuery("SELECT p FROM Project p WHERE p.tenantId = :t AND p.status IN :s ORDER BY p.projectNumber", Project.class)
                .setParameter("t", tenantId.getValue()).setParameter("s", TAKES_COST).setMaxResults(500).getResultList();
        Set<UUID> visible = guard.accessFor(tenantId.getValue(), live.stream().map(Project::getId).toList()).entrySet().stream()
                .filter(e -> e.getValue().view()).map(Map.Entry::getKey).collect(Collectors.toSet());
        return live.stream().filter(p -> visible.contains(p.getId())).map(p -> new Target(p.getId(), p.getProjectNumber(), p.getName(),
                lines.findByProject(p.getId()).stream().map(ProjectCostingImpl::choice).toList())).toList();
    }

    static LineChoice choice(ProjectBudgetLine l) {
        return new LineChoice(l.getId(), l.getCategory() + " — " + l.getDescription());
    }
}
