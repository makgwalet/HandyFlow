package za.co.handyflow.platform.payrollbureau.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.payrollbureau.domain.model.*;
import za.co.handyflow.platform.payrollbureau.domain.repository.*;
import za.co.handyflow.platform.payrollbureau.domain.rules.LeaveRules;
import za.co.handyflow.platform.payrollbureau.dto.PayLeaveDtos.*;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.PublicHolidayRepository;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Leave for the bureau's clients' employees: types, balances and requests. Entered by bureau staff or by the client in the portal.
 * Leave does not change pay; unpaid leave and payout on termination are not handled here.
 */
@Service
@RequiredArgsConstructor
public class PayLeaveService {

    private final PayLeaveTypeRepository typeRepo;
    private final PayLeaveAdjustmentRepository adjustmentRepo;
    private final PayLeaveRequestRepository requestRepo;
    private final PayClientRepository clientRepo;
    private final PayEmployeeRepository employeeRepo;
    private final PayPortalAccessGrantRepository grantRepo;
    private final PublicHolidayRepository holidayRepo;
    private final PayStaffDirectory staffDirectory;

    // ---- bureau side ----

    @Transactional
    public List<LeaveRequest> allRequests(TenantId tenantId) {
        UUID tid = tenantId.getValue();
        List<PayLeaveRequest> all = requestRepo.findAllByTenant(tid);
        Map<UUID, String> staff = staffNames(tid);
        Map<UUID, String> clients = new HashMap<>();
        return all.stream().map(r -> toDto(r, staff, clientName(tid, r.getPayClientId(), clients))).toList();
    }

    @Transactional
    public ClientLeave forClient(TenantId tenantId, UUID clientId) {
        UUID tid = tenantId.getValue();
        clientRepo.findActiveById(tid, clientId).orElseThrow(() -> new ResourceNotFoundException("PayClient", clientId.toString()));
        return build(tid, clientId, LocalDate.now());
    }

    /**
     * One employee's balances for the payslip. Never creates anything, so it is safe inside a read-only transaction:
     * a client that has never opened leave has no types and so no lines.
     */
    @Transactional(readOnly = true)
    public List<Balance> existingBalancesFor(UUID tenantId, UUID clientId, UUID employeeId) {
        if (typeRepo.findByClient(tenantId, clientId).isEmpty()) return List.of();
        return build(tenantId, clientId, LocalDate.now(), false).balances().stream().filter(b -> b.employeeId().equals(employeeId)).toList();
    }

    /** Every balance for a client's active employees, for reports. */
    @Transactional
    public List<Balance> balancesFor(TenantId tenantId, UUID clientId) {
        return build(tenantId.getValue(), clientId, LocalDate.now()).balances();
    }

    @Transactional
    public LeaveType saveType(TenantId tenantId, UUID clientId, TypeRequest req) {
        UUID tid = tenantId.getValue();
        clientRepo.findActiveById(tid, clientId).orElseThrow(() -> new ResourceNotFoundException("PayClient", clientId.toString()));
        String code = req.code().trim().toUpperCase();
        String problem = LeaveRules.typeProblem(code, req.name(), req.daysPerYear());
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INVALID_LEAVE_TYPE");
        PayLeaveType t = types(tid, clientId).stream().filter(x -> x.getCode().equals(code)).findFirst().orElse(null);
        if (t == null) t = PayLeaveType.create(tid, clientId, code, req.name(), req.daysPerYear(), req.paid());
        else t.change(req.name(), req.daysPerYear(), req.paid());
        return toDto(typeRepo.save(t));
    }

    @Transactional
    public LeaveRequest bureauRequest(TenantId tenantId, UUID clientId, UUID userId, CreateRequest req) {
        UUID tid = tenantId.getValue();
        clientRepo.findActiveById(tid, clientId).orElseThrow(() -> new ResourceNotFoundException("PayClient", clientId.toString()));
        PayLeaveRequest r = create(tid, clientId, userId, "BUREAU", req);
        return toDto(r, staffNames(tid), clientName(tid, clientId, new HashMap<>()));
    }

    @Transactional
    public LeaveRequest approve(TenantId tenantId, UUID id, UUID userId, String note) {
        UUID tid = tenantId.getValue();
        PayLeaveRequest r = request(tid, id);
        String problem = LeaveRules.approveProblem(r.getStatus(), r.isOverBalance(), note);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "CANNOT_APPROVE_LEAVE");
        r.approve(userId, note);
        return dto(r);
    }

    @Transactional
    public LeaveRequest reject(TenantId tenantId, UUID id, UUID userId, String note) {
        UUID tid = tenantId.getValue();
        PayLeaveRequest r = request(tid, id);
        String problem = LeaveRules.rejectProblem(r.getStatus(), note);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "CANNOT_REJECT_LEAVE");
        r.reject(userId, note);
        return dto(r);
    }

    @Transactional
    public LeaveRequest cancel(TenantId tenantId, UUID id, UUID userId, String note) {
        UUID tid = tenantId.getValue();
        PayLeaveRequest r = request(tid, id);
        String problem = LeaveRules.cancelProblem(r.getStatus(), note);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "CANNOT_CANCEL_LEAVE");
        r.cancel(userId, note);
        return dto(r);
    }

    @Transactional
    public ClientLeave adjust(TenantId tenantId, UUID clientId, UUID userId, AdjustRequest req) {
        UUID tid = tenantId.getValue();
        clientRepo.findActiveById(tid, clientId).orElseThrow(() -> new ResourceNotFoundException("PayClient", clientId.toString()));
        String problem = LeaveRules.adjustmentProblem(req.days(), req.reason());
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INVALID_ADJUSTMENT");
        PayEmployee emp = employee(tid, req.employeeId(), clientId);
        PayLeaveType type = type(tid, req.leaveTypeId(), clientId);
        LocalDate on = req.effectiveOn() == null ? LocalDate.now() : req.effectiveOn();
        adjustmentRepo.save(PayLeaveAdjustment.create(tid, clientId, emp.getId(), type.getId(), req.days(), req.reason(), on, userId));
        return build(tid, clientId, LocalDate.now());
    }

    // ---- client portal side ----

    @Transactional
    public ClientLeave mine(UUID portalUserId, UUID clientId) {
        PayPortalAccessGrant g = access(portalUserId, clientId);
        return build(g.getTenantId(), clientId, LocalDate.now());
    }

    @Transactional
    public LeaveRequest portalRequest(UUID portalUserId, UUID clientId, CreateRequest req) {
        PayPortalAccessGrant g = access(portalUserId, clientId);
        PayLeaveRequest r = create(g.getTenantId(), clientId, portalUserId, "PORTAL", req);
        return toDto(r, new HashMap<>(), clientName(g.getTenantId(), clientId, new HashMap<>()));
    }

    /** A client can withdraw a request still waiting; once decided it is the bureau's to cancel. */
    @Transactional
    public LeaveRequest portalWithdraw(UUID portalUserId, UUID clientId, UUID id) {
        PayPortalAccessGrant g = access(portalUserId, clientId);
        PayLeaveRequest r = request(g.getTenantId(), id);
        if (!r.getPayClientId().equals(clientId)) throw new ResourceNotFoundException("PayLeaveRequest", id.toString());
        if (!LeaveRules.REQUESTED.equals(r.getStatus())) {
            throw new HandyFlowException("This request has been decided. Ask the bureau to change it.", HttpStatus.BAD_REQUEST, "CANNOT_CANCEL_LEAVE");
        }
        r.cancel(portalUserId, "Withdrawn by the client");
        return toDto(r, new HashMap<>(), clientName(g.getTenantId(), clientId, new HashMap<>()));
    }

    // ---- employee self-service side: always one employee, taken from their access, never from the request ----

    @Transactional
    public ClientLeave forEmployee(UUID tid, UUID clientId, UUID employeeId) {
        ClientLeave all = build(tid, clientId, LocalDate.now());
        return new ClientLeave(all.employees().stream().filter(e -> e.id().equals(employeeId)).toList(), all.types(),
                all.balances().stream().filter(b -> b.employeeId().equals(employeeId)).toList(),
                all.requests().stream().filter(r -> r.employeeId().equals(employeeId)).toList());
    }

    @Transactional
    public LeaveRequest employeeRequest(UUID tid, UUID clientId, UUID employeeId, UUID portalUserId, UUID leaveTypeId, LocalDate start, LocalDate end, String note) {
        PayLeaveRequest r = create(tid, clientId, portalUserId, "EMPLOYEE", new CreateRequest(employeeId, leaveTypeId, start, end, note));
        return toDto(r, new HashMap<>(), clientName(tid, clientId, new HashMap<>()));
    }

    @Transactional
    public LeaveRequest employeeWithdraw(UUID tid, UUID clientId, UUID employeeId, UUID portalUserId, UUID id) {
        PayLeaveRequest r = request(tid, id);
        if (!r.getPayClientId().equals(clientId) || !r.getPayEmployeeId().equals(employeeId)) throw new ResourceNotFoundException("PayLeaveRequest", id.toString());
        if (!LeaveRules.REQUESTED.equals(r.getStatus())) {
            throw new HandyFlowException("This request has been decided. Ask your employer to change it.", HttpStatus.BAD_REQUEST, "CANNOT_CANCEL_LEAVE");
        }
        r.cancel(portalUserId, "Withdrawn by the employee");
        return toDto(r, new HashMap<>(), clientName(tid, clientId, new HashMap<>()));
    }

    // ---- internals ----

    private PayLeaveRequest create(UUID tid, UUID clientId, UUID userId, String source, CreateRequest req) {
        PayEmployee emp = employee(tid, req.employeeId(), clientId);
        PayLeaveType type = type(tid, req.leaveTypeId(), clientId);
        BigDecimal days = req.startDate() != null && req.endDate() != null && !req.endDate().isBefore(req.startDate())
                ? LeaveRules.workingDays(req.startDate(), req.endDate(), holidaySet(req.startDate(), req.endDate())::contains)
                : BigDecimal.ZERO;
        String problem = LeaveRules.requestProblem(req.startDate(), req.endDate(), days, LocalDate.now());
        if (problem == null && emp.getStartDate() != null && req.startDate().isBefore(emp.getStartDate())) problem = "That is before the employee started.";
        if (problem == null && emp.getEndDate() != null && req.endDate().isAfter(emp.getEndDate())) problem = "That is after the employee's last day.";
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INVALID_LEAVE_REQUEST");
        for (PayLeaveRequest other : requestRepo.findByClient(tid, clientId)) {
            if (other.getPayEmployeeId().equals(emp.getId())
                    && (LeaveRules.REQUESTED.equals(other.getStatus()) || LeaveRules.APPROVED.equals(other.getStatus()))
                    && LeaveRules.overlaps(req.startDate(), req.endDate(), other.getStartDate(), other.getEndDate())) {
                throw new HandyFlowException(emp.getFullName() + " already has leave from " + other.getStartDate() + " to " + other.getEndDate() + ".",
                        HttpStatus.BAD_REQUEST, "LEAVE_OVERLAP");
            }
        }
        BigDecimal balance = balanceOf(tid, clientId, emp, type, LocalDate.now());
        boolean over = LeaveRules.overBalance(balance, days);
        return requestRepo.save(PayLeaveRequest.create(tid, clientId, emp, type, req.startDate(), req.endDate(), days, source, req.note(), over, userId));
    }

    private BigDecimal balanceOf(UUID tid, UUID clientId, PayEmployee emp, PayLeaveType type, LocalDate asOf) {
        BigDecimal adj = adjustmentRepo.findByClient(tid, clientId).stream()
                .filter(a -> a.getPayEmployeeId().equals(emp.getId()) && a.getLeaveTypeId().equals(type.getId()))
                .map(PayLeaveAdjustment::getDays).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal taken = requestRepo.findByClient(tid, clientId).stream()
                .filter(r -> r.getPayEmployeeId().equals(emp.getId()) && r.getLeaveTypeId().equals(type.getId()) && LeaveRules.APPROVED.equals(r.getStatus()))
                .map(PayLeaveRequest::getDays).reduce(BigDecimal.ZERO, BigDecimal::add);
        return LeaveRules.balance(LeaveRules.accrued(type.getDaysPerYear(), emp.getStartDate(), asOf), adj, taken);
    }

    private ClientLeave build(UUID tid, UUID clientId, LocalDate asOf) { return build(tid, clientId, asOf, true); }

    private ClientLeave build(UUID tid, UUID clientId, LocalDate asOf, boolean createDefaults) {
        List<PayLeaveType> types = createDefaults ? types(tid, clientId) : typeRepo.findByClient(tid, clientId);
        List<PayEmployee> employees = employeeRepo.findActiveByClient(clientId);
        List<PayLeaveAdjustment> adjustments = adjustmentRepo.findByClient(tid, clientId);
        List<PayLeaveRequest> requests = requestRepo.findByClient(tid, clientId);
        List<Balance> balances = new ArrayList<>();
        for (PayEmployee e : employees) {
            for (PayLeaveType t : types) {
                BigDecimal adj = adjustments.stream().filter(a -> a.getPayEmployeeId().equals(e.getId()) && a.getLeaveTypeId().equals(t.getId()))
                        .map(PayLeaveAdjustment::getDays).reduce(BigDecimal.ZERO, BigDecimal::add);
                BigDecimal taken = sumDays(requests, e.getId(), t.getId(), LeaveRules.APPROVED);
                BigDecimal pending = sumDays(requests, e.getId(), t.getId(), LeaveRules.REQUESTED);
                BigDecimal accrued = LeaveRules.accrued(t.getDaysPerYear(), e.getStartDate(), asOf);
                balances.add(new Balance(e.getId(), e.getFullName(), t.getId(), t.getName(), accrued, adj, taken, pending, LeaveRules.balance(accrued, adj, taken)));
            }
        }
        Map<UUID, String> staff = staffNames(tid);
        String clientName = clientName(tid, clientId, new HashMap<>());
        return new ClientLeave(
                employees.stream().map(e -> new EmployeeOption(e.getId(), e.getFullName())).toList(),
                types.stream().map(this::toDto).toList(), balances,
                requests.stream().map(r -> toDto(r, staff, clientName)).toList());
    }

    private BigDecimal sumDays(List<PayLeaveRequest> requests, UUID employeeId, UUID typeId, String status) {
        return requests.stream().filter(r -> r.getPayEmployeeId().equals(employeeId) && r.getLeaveTypeId().equals(typeId) && status.equals(r.getStatus()))
                .map(PayLeaveRequest::getDays).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** The client's leave types; the three standard ones are made the first time they are needed. */
    private List<PayLeaveType> types(UUID tid, UUID clientId) {
        List<PayLeaveType> existing = typeRepo.findByClient(tid, clientId);
        if (!existing.isEmpty()) return existing;
        for (LeaveRules.DefaultType d : LeaveRules.DEFAULTS) {
            typeRepo.save(PayLeaveType.create(tid, clientId, d.code(), d.name(), d.daysPerYear(), true));
        }
        return typeRepo.findByClient(tid, clientId);
    }

    private PayLeaveType type(UUID tid, UUID id, UUID clientId) {
        PayLeaveType t = typeRepo.findByTenantAndId(tid, id).orElseThrow(() -> new ResourceNotFoundException("PayLeaveType", id.toString()));
        if (!t.getPayClientId().equals(clientId)) throw new ResourceNotFoundException("PayLeaveType", id.toString());
        return t;
    }

    private PayEmployee employee(UUID tid, UUID id, UUID clientId) {
        PayEmployee e = employeeRepo.findActiveById(tid, id).orElseThrow(() -> new HandyFlowException(
                "That employee was not found.", HttpStatus.BAD_REQUEST, "EMPLOYEE_NOT_FOUND"));
        if (!e.getPayClientId().equals(clientId)) throw new HandyFlowException("That employee does not belong to this client.", HttpStatus.BAD_REQUEST, "EMPLOYEE_NOT_FOUND");
        return e;
    }

    private PayLeaveRequest request(UUID tid, UUID id) {
        return requestRepo.findByTenantAndId(tid, id).orElseThrow(() -> new ResourceNotFoundException("PayLeaveRequest", id.toString()));
    }

    private Set<LocalDate> holidaySet(LocalDate from, LocalDate to) {
        return new HashSet<>(holidayRepo.datesBetween(from, to));
    }

    private PayPortalAccessGrant access(UUID portalUserId, UUID clientId) {
        return grantRepo.findActiveGrant(portalUserId, clientId)
                .orElseThrow(() -> new HandyFlowException("You don't have access to this client", HttpStatus.FORBIDDEN, "NO_ACCESS"));
    }

    private Map<UUID, String> staffNames(UUID tid) {
        return staffDirectory.activeStaff(tid).stream().collect(Collectors.toMap(s -> s.userId(), s -> s.name(), (a, b) -> a));
    }

    private String clientName(UUID tid, UUID clientId, Map<UUID, String> cache) {
        return cache.computeIfAbsent(clientId, id -> clientRepo.findActiveById(tid, id).map(PayClient::getTradingName).orElse("Unknown client"));
    }

    private LeaveRequest dto(PayLeaveRequest r) {
        UUID tid = r.getTenantId();
        return toDto(r, staffNames(tid), clientName(tid, r.getPayClientId(), new HashMap<>()));
    }

    private LeaveType toDto(PayLeaveType t) { return new LeaveType(t.getId(), t.getCode(), t.getName(), t.getDaysPerYear(), t.isPaid()); }

    private LeaveRequest toDto(PayLeaveRequest r, Map<UUID, String> staff, String clientName) {
        String by = "EMPLOYEE".equals(r.getSource()) ? "Employee" : "PORTAL".equals(r.getSource()) ? "Client" : (r.getRequestedBy() == null ? null : staff.get(r.getRequestedBy()));
        return new LeaveRequest(r.getId(), r.getPayClientId(), clientName, r.getPayEmployeeId(), r.getEmployeeName(), r.getLeaveTypeId(), r.getLeaveTypeName(),
                r.getStartDate(), r.getEndDate(), r.getDays(), r.getStatus(), r.getSource(), r.getNote(), r.isOverBalance(), by, r.getRequestedAt(),
                r.getDecidedBy() == null ? null : staff.getOrDefault(r.getDecidedBy(), "Client"), r.getDecidedAt(), r.getDecisionNote());
    }
}
