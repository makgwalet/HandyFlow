package za.co.handyflow.platform.hr.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.hr.domain.model.EmployeeRules;
import za.co.handyflow.platform.hr.domain.model.ForeignIdentityRules;
import za.co.handyflow.platform.hr.domain.model.HrEmployee;
import za.co.handyflow.platform.hr.domain.repository.HrEmployeeRepository;
import za.co.handyflow.platform.hr.dto.EmployeeViewResponse;
import za.co.handyflow.platform.hr.dto.ForeignIdentity;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.*;

/**
 * Employees as one person may see them. Works on the entity directly, so {@code HrService.getEmployee} and the
 * {@code EmployeeResponse} that other modules use stay as they are.
 */
@Service
@RequiredArgsConstructor
public class EmployeeViewService {

    private final HrEmployeeRepository employeeRepo;
    private final EmployeeAuditService audit;

    @Transactional(readOnly = true)
    public Page<EmployeeViewResponse> list(TenantId tenantId, String status, String search, Pageable pageable,
                                           Set<String> held, UUID actorUserId) {
        if (teamView(tenantId, held, actorUserId)) {
            Set<UUID> team = teamOf(tenantId, actorUserId);
            if (team.isEmpty()) return new PageImpl<>(List.of(), pageable, 0);
            return employeeRepo.findTeam(tenantId, team, status, search == null || search.isBlank() ? null : search, pageable).map(e -> view(e, Map.of(), Set.of()));
        }
        return views(tenantId, employeeRepo.findAllActive(tenantId, status, search, pageable), held);
    }

    /**
     * The employees whose work permit or passport ends within the given number of days (those already ended included). Identity documents
     * are personal data, so only a caller who may see personal data may ask; the rows carry the documents and their dates as they do in the list.
     */
    @Transactional(readOnly = true)
    public Page<EmployeeViewResponse> listExpiring(TenantId tenantId, String status, String search, int withinDays, java.time.LocalDate today,
                                                   Pageable pageable, Set<String> held) {
        if (!HrAccess.sensitive(held)) throw new AccessDeniedException("You may not look at identity documents.");
        String problem = ForeignIdentityRules.filterProblem(withinDays);
        if (problem != null) throw new IllegalArgumentException(problem);
        return views(tenantId, employeeRepo.findAllActiveExpiring(tenantId, status, search, ForeignIdentityRules.filterLimit(today, withinDays), pageable), held);
    }

    @Transactional
    public EmployeeViewResponse get(TenantId tenantId, UUID id, Set<String> held, UUID actorUserId) {
        HrEmployee e = employeeRepo.findActiveById(tenantId, id).orElseThrow(() -> new ResourceNotFoundException("Employee", id.toString()));
        boolean team = teamView(tenantId, held, actorUserId);
        if (team && !teamOf(tenantId, actorUserId).contains(id)) {
            throw new AccessDeniedException("You can only see the people in your own team.");
        }
        Set<String> effective = team ? Set.of() : held;
        if (!team && HrAccess.sensitive(held)) audit.recordViewOnce(tenantId, id, "VIEWED_PERSONAL_DATA", actorUserId);
        if (!team && HrAccess.compensation(held)) audit.recordViewOnce(tenantId, id, "VIEWED_PAY", actorUserId);
        return view(e, managerNames(tenantId, List.of(e)), effective);
    }

    /** Team-only reading applies to an HR_TEAM_READ holder, and to a line manager with no wider HR access. Admins are never asked about reporting lines. */
    private boolean teamView(TenantId tenantId, Set<String> held, UUID actorUserId) {
        if (HrAccess.seesAll(held)) return false;
        return HrAccess.teamOnly(held, HrAccess.teamOnly(held) || isLineManager(tenantId, actorUserId));
    }

    /** Whether anyone who is not terminated reports directly to the employee linked to this login. */
    public boolean isLineManager(TenantId tenantId, UUID actorUserId) {
        return actorUserId != null && employeeRepo.hasDirectReports(tenantId, actorUserId);
    }

    /** The people who report directly to the employee linked to this login (not the person themselves). */
    public Set<UUID> directReportsOf(TenantId tenantId, UUID actorUserId) {
        return actorUserId == null ? Set.of() : new HashSet<>(employeeRepo.directReportsOf(tenantId, actorUserId));
    }

    /** The people who report, directly or through others, to the employee linked to this login. */
    public Set<UUID> teamOf(TenantId tenantId, UUID actorUserId) {
        return actorUserId == null ? Set.of() : new HashSet<>(employeeRepo.teamOf(tenantId, actorUserId));
    }

    private Page<EmployeeViewResponse> views(TenantId tenantId, Page<HrEmployee> page, Set<String> held) {
        Map<UUID, String> names = managerNames(tenantId, page.getContent());
        return page.map(e -> view(e, names, held));
    }

    /** The names of these people's managers, and of nobody else. */
    private Map<UUID, String> managerNames(TenantId tenantId, List<HrEmployee> of) {
        Set<UUID> managers = of.stream().map(HrEmployee::getManagerId).filter(Objects::nonNull).collect(java.util.stream.Collectors.toSet());
        Map<UUID, String> m = new HashMap<>();
        if (!managers.isEmpty()) for (Object[] r : employeeRepo.findNames(tenantId, managers)) m.put((UUID) r[0], r[1] + " " + r[2]);
        return m;
    }

    static EmployeeViewResponse view(HrEmployee e, Map<UUID, String> names, Set<String> held) {
        boolean sensitive = HrAccess.sensitive(held);
        boolean pay = HrAccess.compensation(held);
        return new EmployeeViewResponse(
                e.getId(), e.getEmployeeNumber(), e.getFirstName(), e.getLastName(), e.getFullName(),
                e.getEmail(), e.getPhone(), e.getEmploymentType(), e.getJobTitle(), e.getDepartment(),
                e.getStartDate(), e.getEndDate(), e.getStatus(), e.getManagerId(),
                e.getManagerId() == null ? null : names.get(e.getManagerId()), e.getUserId(),
                sensitive, pay,
                sensitive ? e.getIdNumber() : null, sensitive ? e.getTaxNumber() : null, sensitive ? e.getDateOfBirth() : null,
                sensitive ? e.getGender() : null, sensitive ? e.getRace() : null,
                sensitive ? e.getEmergencyContactName() : null, sensitive ? e.getEmergencyContactPhone() : null,
                sensitive ? e.getTerminationReason() : null,
                pay ? e.getGrossSalary() : null, pay ? e.getPayFrequency() : null,
                pay ? e.getMedicalAidContribution() : null, pay ? e.getPensionContribution() : null,
                pay ? e.getTravelAllowance() : null, pay ? e.getBankName() : null,
                pay ? EmployeeRules.maskAccount(e.getBankAccountNumber()) : null, pay ? e.getBankBranchCode() : null,
                sensitive ? new ForeignIdentity(e.getPassportNumber(), e.getPassportCountry(), e.getPassportExpiry(),
                        e.getWorkPermitType(), e.getWorkPermitNumber(), e.getWorkPermitExpiry()) : null,
                pay ? e.getBankAccountType() : null);
    }
}
