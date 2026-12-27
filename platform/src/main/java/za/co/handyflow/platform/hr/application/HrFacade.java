package za.co.handyflow.platform.hr.application;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.hr.application.internal.HrService;
import org.springframework.data.domain.PageRequest;
import za.co.handyflow.platform.hr.dto.AddDisciplinaryRequest;
import za.co.handyflow.platform.hr.dto.CreateEmployeeRequest;
import za.co.handyflow.platform.hr.dto.DisciplinaryResponse;
import za.co.handyflow.platform.hr.EmployeePay;
import za.co.handyflow.platform.hr.EmployeeSummary;
import za.co.handyflow.platform.hr.dto.EmployeeResponse;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Public entry point for other modules that need to create, look up, or
 * update HR employee records — matches the same pattern AccountingFacade
 * already established (thin pass-through to the real internal service,
 * no logic reimplemented here).
 * <p>
 * WHY THIS EXISTS: before this class, there was no public way to reach HR
 * from outside the module. Recruiter's RecruiterService worked around that
 * by importing HrService directly from hr.application.internal — reaching
 * past HR's own ".internal" convention, and contradicting recruiter's own
 * package-info.java, which never declared "hr" as an allowed dependency.
 * This facade is the fix — see HandyFlow BOS Discovery doc, Section 15.2.
 * <p>
 * DESIGN NOTE — shared identifier, not shared entity: HR keeps full
 * ownership of the Employee record and its own business rules (leave
 * balance seeding, employee numbering, BCEA minimums). Callers never see
 * or manipulate HrEmployee directly — only this DTO-shaped contract. This
 * is deliberate: it's the "shared identifier, not shared entity" pattern
 * from Section 22.3/22.10 of the discovery doc, and this facade is the
 * first real implementation of it. Every future People-subdomain
 * integration (Security->HR per 15.4, any future payroll-bureau work)
 * should follow this same shape rather than inventing a new one.
 * <p>
 * WHY findEmployeeById returns Optional instead of throwing: HrService's
 * own getEmployee() throws ResourceNotFoundException on a miss, which is
 * correct for HR's own API (a missing employee there is usually a bug in
 * the request). For a cross-module existence check, though, "not found" is
 * an expected, non-exceptional outcome — a caller asking "does this person
 * already have an HR record" shouldn't need a try/catch for the normal
 * case. This facade absorbs that translation so callers get a natural
 * Optional-based API instead of exception-driven control flow.
 */
@Service
@RequiredArgsConstructor
public class HrFacade {

    private final HrService hrService;

    /**
     * Creates a new HR employee record — full BCEA leave-balance seeding,
     * proper sequential employee numbering, exactly as if created through
     * HR's own UI. Nothing about this bypasses any HR validation or
     * business rule; it's the same HrService.createEmployee() the HR
     * module's own controller calls.
     */
    public EmployeeSummary createEmployee(TenantId tenantId, CreateEmployeeRequest req) {
        return EmployeeSummary.from(hrService.createEmployee(tenantId, req));
    }

    /**
     * Updates an existing HR employee record. Throws ResourceNotFoundException
     * if the employee doesn't exist for this tenant — a genuine caller error
     * (you can't update a record you don't have the id for), not a case that
     * should be silently absorbed the way findEmployeeById's miss is.
     */
    public EmployeeSummary updateEmployee(TenantId tenantId, UUID employeeId, CreateEmployeeRequest req) {
        return EmployeeSummary.from(hrService.updateEmployee(tenantId, employeeId, req));
    }

    /**
     * Looks up an employee by id. Returns empty rather than throwing when
     * not found — see class Javadoc for why this differs from HR's own
     * internal getEmployee().
     */
    public Optional<EmployeeSummary> findEmployeeById(TenantId tenantId, UUID employeeId) {
        try {
            EmployeeSummary s = EmployeeSummary.from(hrService.getEmployee(tenantId, employeeId));
            // from(EmployeeResponse) cannot carry the login link, so add it: callers that alert a person on their phone need it.
            UUID userId = hrService.linkedUserId(tenantId, employeeId).orElse(null);
            return Optional.of(new EmployeeSummary(s.id(), s.employeeNumber(), s.firstName(), s.lastName(), s.fullName(), s.email(), s.phone(),
                    s.jobTitle(), s.department(), s.status(), s.managerId(), userId));
        } catch (ResourceNotFoundException e) {
            return Optional.empty();
        }
    }

    /** Links the sign-in of a field worker to their record, exactly as HR's own endpoint does. Refused when the record or the sign-in has another link. */
    public void linkSignIn(TenantId tenantId, UUID employeeId, UUID userId, UUID actor) { hrService.linkUser(tenantId, employeeId, userId, actor); }

    /** The employee record linked to a signed-in user, or empty when the login is not linked to one. */
    public Optional<EmployeeSummary> findEmployeeByUserId(TenantId tenantId, UUID userId) {
        return hrService.findEmployeeByUserId(tenantId, userId).map(EmployeeSummary::from);
    }

    /**
     * The pay of an employee, for labour costing only. Callers must already have checked that the person asking may see
     * salaries; this call does not.
     */
    public Optional<EmployeePay> findEmployeePay(TenantId tenantId, UUID employeeId) {
        try {
            EmployeeResponse e = hrService.getEmployee(tenantId, employeeId);
            return Optional.of(new EmployeePay(e.grossSalary(), e.payFrequency()));
        } catch (ResourceNotFoundException e) {
            return Optional.empty();
        }
    }

    /**
     * Cheap existence check for callers that only need a yes/no answer
     * (e.g. "has this applicant already been converted") without paying
     * for a full EmployeeResponse mapping.
     */
    public boolean employeeExists(TenantId tenantId, UUID employeeId) {
        return findEmployeeById(tenantId, employeeId).isPresent();
    }

    /** Employees matching a name, number or ID search, for pickers in other modules (at most `limit`, newest first as HR orders them). */
    public List<EmployeeSummary> searchEmployees(TenantId tenantId, String search, int limit) {
        return hrService.getEmployees(tenantId, null, search, PageRequest.of(0, Math.max(1, Math.min(limit, 50)))).getContent().stream()
                .map(EmployeeSummary::from).toList();
    }

    /** Opens a disciplinary case for an employee, exactly as HR's own endpoint does. */
    public DisciplinaryResponse addDisciplinary(TenantId tenantId, UUID employeeId, AddDisciplinaryRequest req, UUID issuedBy) {
        return hrService.addDisciplinary(tenantId, employeeId, req, issuedBy);
    }

    /** One disciplinary case of an employee, if it still exists. */
    public Optional<DisciplinaryResponse> findDisciplinary(TenantId tenantId, UUID employeeId, UUID disciplinaryId) {
        try {
            return hrService.getDisciplinary(tenantId, employeeId).stream().filter(d -> d.id().equals(disciplinaryId)).findFirst();
        } catch (ResourceNotFoundException e) {
            return Optional.empty();
        }
    }

    /** Everyone not yet terminated, with job title, department, manager and login link, for matrices and team views. */
    public List<EmployeeSummary> activeEmployees(TenantId tenantId) {
        return hrService.notTerminatedSummaries(tenantId);
    }

    /** The people who report directly to this manager and are not terminated. */
    public List<EmployeeSummary> directReports(TenantId tenantId, UUID managerId) {
        if (managerId == null) return List.of();
        return hrService.notTerminatedSummaries(tenantId).stream().filter(e -> managerId.equals(e.managerId())).toList();
    }

    /** One employee including reporting line and login link, if they still exist. */
    public Optional<EmployeeSummary> findLinkedEmployee(TenantId tenantId, UUID employeeId) {
        return hrService.findSummary(tenantId, employeeId);
    }
}
