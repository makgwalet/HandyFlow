package za.co.handyflow.platform.projects.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.projects.application.internal.CapacityRules.Alloc;
import za.co.handyflow.platform.projects.domain.enums.ProjectStatus;
import za.co.handyflow.platform.projects.domain.model.Project;
import za.co.handyflow.platform.projects.domain.model.ProjectResource;
import za.co.handyflow.platform.projects.domain.repository.ProjectRepository;
import za.co.handyflow.platform.projects.domain.repository.ProjectResourceRepository;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * People booked per week across the projects the signed-in person can see (a person limited to their own projects sees only those,
 * so a colleague's bookings elsewhere are not counted for them). Only people (HUMAN resources) on projects not closed or cancelled;
 * a booking with no dates uses its project's dates.
 */
@Service
@RequiredArgsConstructor
public class ProjectCapacityService {

    public record Capacity(LocalDate from, int weeks, List<CapacityRules.Person> people, boolean limitedToYourProjects) {}

    private final ProjectRepository projects;
    private final ProjectResourceRepository resources;
    private final ProjectAccessGuard access;

    @Transactional(readOnly = true)
    public Capacity capacity(TenantId tenant, LocalDate from, Integer weeks) {
        int w = CapacityRules.clampWeeks(weeks);
        LocalDate start = CapacityRules.mondayOf(from == null ? LocalDate.now() : from);
        UUID memberUser = access.memberScopeUserId();
        List<Project> scope = (memberUser != null ? projects.findActiveForMember(tenant.getValue(), memberUser, Pageable.unpaged())
                : projects.findActive(tenant.getValue(), Pageable.unpaged())).getContent();
        List<Alloc> allocs = new ArrayList<>();
        for (Project p : scope) {
            if (p.getStatus() == ProjectStatus.CLOSED || p.getStatus() == ProjectStatus.COMPLETED || p.getStatus() == ProjectStatus.CANCELLED) continue;
            String label = p.getProjectNumber() + " " + p.getName();
            for (ProjectResource r : resources.findByProject(p.getId())) {
                if (!"HUMAN".equals(r.getResourceType())) continue;
                LocalDate s = r.getStartDate() != null ? r.getStartDate() : p.getStartDate();
                LocalDate e = r.getEndDate() != null ? r.getEndDate() : (r.getStartDate() != null ? null : p.getEndDate());
                String key = r.getResourceId() != null ? r.getResourceId().toString() : r.getResourceName().trim().toLowerCase(Locale.ROOT);
                allocs.add(new Alloc(key, r.getResourceName(), r.getRole(), p.getId(), label, r.getAllocationPct(), s, e));
            }
        }
        return new Capacity(start, w, CapacityRules.build(allocs, start, w), memberUser != null);
    }
}
