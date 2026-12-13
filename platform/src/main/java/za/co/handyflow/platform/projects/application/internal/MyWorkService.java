package za.co.handyflow.platform.projects.application.internal;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.projects.application.internal.MyWorkRules.Item;
import za.co.handyflow.platform.projects.application.internal.MyWorkRules.Kind;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Open tasks, snags, RFIs, issues and actions assigned to one person, across the projects that are still running.
 * Only what is assigned to them, so it never shows anything they were not given. Each list is capped, so one very
 * busy person cannot make this call slow.
 */
@Service
public class MyWorkService {

    static final int PER_KIND_LIMIT = 200;
    private static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");
    private static final String LIVE = "p.status IN ('PLANNING','ACTIVE','ON_HOLD')";

    @PersistenceContext
    private EntityManager em;

    @Transactional(readOnly = true)
    public List<Item> forUser(UUID tenantId, UUID userId) {
        LocalDate today = LocalDate.now(SAST);
        List<Item> all = new ArrayList<>();
        add(all, today, Kind.TASK,
                "SELECT t.id, p.id, p.name, t.taskNumber, t.title, t.status, t.plannedEnd FROM ProjectTask t, Project p "
                        + "WHERE p.id = t.projectId AND t.tenantId = :tid AND t.assigneeId = :uid "
                        + "AND t.status NOT IN ('COMPLETED','CANCELLED') AND " + LIVE, tenantId, userId);
        add(all, today, Kind.SNAG,
                "SELECT s.id, p.id, p.name, s.snagNumber, s.title, s.status, s.dueDate FROM SnagItem s, Project p "
                        + "WHERE p.id = s.projectId AND s.tenantId = :tid AND s.assignedTo = :uid "
                        + "AND s.status IN ('OPEN','IN_PROGRESS') AND " + LIVE, tenantId, userId);
        add(all, today, Kind.RFI,
                "SELECT r.id, p.id, p.name, r.rfiNumber, r.title, r.status, r.dueDate FROM ProjectRfi r, Project p "
                        + "WHERE p.id = r.projectId AND r.tenantId = :tid AND r.assignedToId = :uid "
                        + "AND r.status = 'SUBMITTED' AND " + LIVE, tenantId, userId);
        add(all, today, Kind.ISSUE,
                "SELECT i.id, p.id, p.name, i.issueNumber, i.title, i.status, i.dueDate FROM ProjectIssue i, Project p "
                        + "WHERE p.id = i.projectId AND i.tenantId = :tid AND i.ownerId = :uid "
                        + "AND i.status NOT IN ('RESOLVED','CLOSED') AND " + LIVE, tenantId, userId);
        add(all, today, Kind.ACTION,
                "SELECT a.id, p.id, p.name, '', a.title, a.status, a.dueDate FROM ProjectActionItem a, Project p "
                        + "WHERE p.id = a.projectId AND a.tenantId = :tid AND a.ownerId = :uid "
                        + "AND a.status = 'OPEN' AND " + LIVE, tenantId, userId);
        return MyWorkRules.sorted(all);
    }

    private void add(List<Item> out, LocalDate today, Kind kind, String jpql, UUID tenantId, UUID userId) {
        @SuppressWarnings("unchecked")
        List<Object[]> rows = em.createQuery(jpql)
                .setParameter("tid", tenantId).setParameter("uid", userId)
                .setMaxResults(PER_KIND_LIMIT).getResultList();
        for (Object[] r : rows) {
            out.add(MyWorkRules.item(kind, (UUID) r[0], (UUID) r[1], (String) r[2], (String) r[3], (String) r[4],
                    (String) r[5], (LocalDate) r[6], today));
        }
    }
}
