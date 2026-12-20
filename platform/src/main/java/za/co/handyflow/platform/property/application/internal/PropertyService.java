package za.co.handyflow.platform.property.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.property.domain.model.*;
import za.co.handyflow.platform.property.domain.repository.*;
import za.co.handyflow.platform.property.dto.*;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.EmailTemplates;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * FIX: backlog 1.6 — createPaymentRecord()/recordPayment() now post to
 * the general ledger via AccountingFacade. The field/imports/account-
 * code constants/findAccountByCode() helper referenced by
 * postRentalRevenueJournal() were never actually added in an earlier
 * pass — that method was calling accountingFacade, AR_ACCOUNT_CODE,
 * REVENUE_ACCOUNT_CODE, and findAccountByCode(), none of which existed
 * anywhere in this file. This was a live compile error until now, not
 * a design gap.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PropertyService {

    private final PropertyRepository     propertyRepository;
    private final UnitRepository         unitRepository;
    private final LeaseRepository        leaseRepository;
    private final LeasePaymentRepository paymentRepository;
    private final InspectionRepository   inspectionRepository;
    private final EmailService           emailService;
    // Every money event on a lease (charges, receipts, credits, journals) goes through the ledger.
    private final LedgerService          ledger;
    private final LeaseWorkflowSettings  workflow;
    private final LeaseHistory           leaseHistory;
    private final PropertyScopeService   scope;

    // ── Properties ────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Page<PropertyResponse> getProperties(TenantId tenantId, Pageable pageable) {
        Map<UUID, long[]> countsByProperty = propertyRepository.countUnitsByProperty(tenantId).stream()
                .collect(Collectors.toMap(
                        row -> (UUID) row[0],
                        row -> new long[]{
                                ((Number) row[1]).longValue(),
                                ((Number) row[2]).longValue(),
                                ((Number) row[3]).longValue()
                        }));

        List<UUID> only = scope.allowed(tenantId);
        var found = only.isEmpty() ? propertyRepository.findAllActive(tenantId, pageable) : propertyRepository.findAllActiveIn(tenantId, only, pageable);
        return found
                .map(p -> {
                    long[] counts = countsByProperty.getOrDefault(p.getId(), new long[]{0L, 0L, 0L});
                    return toPropertyResponse(p, List.of(), counts[0], counts[1], counts[2]);
                });
    }

    @Transactional(readOnly = true)
    public PropertyResponse getProperty(TenantId tenantId, UUID id) {
        Property property = propertyRepository
                .findActiveByIdWithUnits(tenantId, id)
                .orElseThrow(() -> new ResourceNotFoundException("Property", id.toString()));

        List<UnitResponse> units = property.getUnits().stream()
                .filter(u -> !u.isDeleted())
                .map(this::toUnitResponse)
                .toList();

        return toPropertyResponse(property, units);
    }

    @Transactional
    public PropertyResponse createProperty(TenantId tenantId, CreatePropertyRequest req) {
        Property property = Property.create(tenantId, req.name(), req.propertyType(),
                req.address(), req.description(), req.customerId(),
                req.purchasePrice(), req.marketValue());
        propertyRepository.save(property);
        log.info("Created property={} tenant={}", property.getName(), tenantId);
        return toPropertyResponse(property, List.of());
    }

    @Transactional
    public void deleteProperty(TenantId tenantId, UUID id) {
        Property property = propertyRepository.findActiveById(tenantId, id)
                .orElseThrow(() -> new ResourceNotFoundException("Property", id.toString()));
        boolean hasActiveLease = property.getUnits().stream()
                .anyMatch(u -> leaseRepository.findActiveLease(u.getId()).isPresent());
        if (hasActiveLease)
            throw new HandyFlowException(
                    "Cannot delete a property with active leases. Terminate all leases first.",
                    HttpStatus.CONFLICT, "PROPERTY_HAS_ACTIVE_LEASES");
        // The units go with the property, so they cannot be leased or listed afterwards.
        property.getUnits().stream().filter(u -> !u.isDeleted()).forEach(u -> u.softDelete(null));
        property.softDelete(null);
        propertyRepository.save(property);
    }

    // ── Units ─────────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Page<UnitResponse> getUnits(TenantId tenantId, UUID propertyId,
                                       String status, Pageable pageable) {
        List<UUID> only = scope.allowed(tenantId);
        if (propertyId != null) {
            if (!PropertyScopeRules.allows(only, propertyId))
                throw new HandyFlowException("You do not have access to this property", HttpStatus.FORBIDDEN, "PROPERTY_SCOPE");
            return unitRepository.findByProperty(tenantId, propertyId, pageable).map(this::toUnitResponse);
        }
        if (!only.isEmpty())
            return (status != null ? unitRepository.findByStatusIn(tenantId, only, status.toUpperCase(), pageable)
                                   : unitRepository.findAllActiveIn(tenantId, only, pageable)).map(this::toUnitResponse);
        if (status != null)
            return unitRepository.findByStatus(tenantId, status.toUpperCase(), pageable).map(this::toUnitResponse);
        return unitRepository.findAllActive(tenantId, pageable).map(this::toUnitResponse);
    }

    @Transactional
    public UnitResponse addUnit(TenantId tenantId, UUID propertyId, CreateUnitRequest req) {
        Property property = propertyRepository.findActiveById(tenantId, propertyId)
                .orElseThrow(() -> new ResourceNotFoundException("Property", propertyId.toString()));

        if (unitRepository.unitNumberTaken(tenantId, propertyId, req.unitNumber().trim().toUpperCase()))
            throw new IllegalArgumentException(
                    "Unit number " + req.unitNumber() + " already exists in this property");

        Unit unit = Unit.create(tenantId, property, req.unitNumber(), req.unitType(),
                req.floorNumber(), req.sizeSqm(), req.baseRent(),
                req.depositAmount(), req.furnished());
        unitRepository.save(unit);
        return toUnitResponse(unit);
    }

    // ── Leases ────────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Page<LeaseResponse> getLeases(TenantId tenantId, String status, Pageable pageable) {
        List<UUID> only = scope.allowed(tenantId);
        boolean all = status == null || status.isBlank();
        var page = only.isEmpty()
                ? (all ? leaseRepository.findAllActive(tenantId, pageable) : leaseRepository.findByStatus(tenantId, status.toUpperCase(), pageable))
                : (all ? leaseRepository.findAllActiveIn(tenantId, only, pageable) : leaseRepository.findByStatusIn(tenantId, only, status.toUpperCase(), pageable));
        return page.map(this::toLeaseResponse);
    }

    @Transactional(readOnly = true)
    public LeaseResponse getLease(TenantId tenantId, UUID id) {
        return leaseRepository.findActiveById(tenantId, id)
                .map(this::toLeaseResponse)
                .orElseThrow(() -> new ResourceNotFoundException("Lease", id.toString()));
    }

    @Transactional
    public LeaseResponse createLease(TenantId tenantId, UUID unitId, CreateLeaseRequest req) {
        Unit unit = unitRepository.findActiveById(tenantId, unitId)
                .orElseThrow(() -> new ResourceNotFoundException("Unit", unitId.toString()));

        String datesProblem = PropertyRules.leaseDatesProblem(req.startDate(), req.endDate());
        if (datesProblem != null)
            throw new HandyFlowException(datesProblem, HttpStatus.BAD_REQUEST, "INVALID_LEASE_DATES");

        boolean governed = workflow.enabled(tenantId);
        if (!governed) leaseRepository.findActiveLease(unitId).ifPresent(existing -> {
            throw new IllegalStateException(
                    "Unit already has an active lease. Terminate it before creating a new one.");
        });

        Lease lease = Lease.create(tenantId, unitId, req.customerId(),
                req.lesseeName(), req.lesseeIdNumber(), req.lesseeEmail(),
                req.lesseePhone(), req.startDate(), req.endDate(),
                req.monthlyRent(), req.depositAmount(), req.paymentDay(),
                req.escalationRate(), req.notes());
        lease.setVatTreatment(vatFor(unit, req.vatTreatment()));
        if (governed) lease.setLifecycleStatus("DRAFT");   // the lease is not live until it is reviewed, signed and has started
        leaseRepository.saveAndFlush(lease);
        leaseHistory.record(tenantId, lease.getId(), null, governed ? "DRAFT" : "ACTIVE", "Lease created", null, currentUser(), governed ? "CREATED" : "CREATED (no workflow)");
        if (!governed) startLease(tenantId, lease, unit);

        log.info("Lease created unit={} lessee={}", unitId, req.lesseeName());
        return toLeaseResponse(lease);
    }

    /**
     * Makes a lease live: the first rent term, the deposit charge, the unit marked occupied and the welcome email.
     * Without the lifecycle this happens when the lease is created; with it, when the lease becomes ACTIVE (its start date, once signed).
     */
    private void startLease(TenantId tenantId, Lease lease, Unit unit) {
        ledger.recordTerm(tenantId, lease.getId(), lease.getStartDate(), lease.getMonthlyRent(), "OPENING");
        // The deposit is a charge on the lease (a liability, not income); receipts matched to it make up the deposit register.
        if (lease.getDepositAmount() != null && lease.getDepositAmount().signum() > 0)
            ledger.postCharge(tenantId, ledger.lease(tenantId, lease.getId()), "DEPOSIT", "Deposit", null, null, lease.getStartDate(),
                    lease.getDepositAmount(), "EXEMPT", null, currentUser(), null);

        unit.occupy();
        unitRepository.save(unit);

        if (lease.getLesseeEmail() != null && !lease.getLesseeEmail().isBlank()) {
            final String propertyName = unit.getProperty().getName();
            final String unitNumber = unit.getUnitNumber();
            // Sent only once the lease has really been saved (an insert that fails at commit must not have emailed anyone).
            afterCommit(() -> emailService.send(
                    lease.getLesseeEmail(),
                    "Your lease agreement — " + propertyName,
                    EmailTemplates.leaseCreated(
                            lease.getLesseeName(),
                            propertyName,
                            unitNumber,
                            lease.getStartDate().toString(),
                            lease.getEndDate() != null ? lease.getEndDate().toString() : "Month-to-month",
                            lease.getMonthlyRent().toString(),
                            lease.getPaymentDay())));
        }
    }

    /** Called by the lifecycle when a signed lease reaches its start date. The lease row is already ACTIVE. */
    @Transactional
    public void commenceLease(TenantId tenantId, UUID leaseId) {
        Lease lease = leaseRepository.findActiveById(tenantId, leaseId)
                .orElseThrow(() -> new ResourceNotFoundException("Lease", leaseId.toString()));
        Unit unit = unitRepository.findActiveById(tenantId, lease.getUnitId())
                .orElseThrow(() -> new ResourceNotFoundException("Unit", lease.getUnitId().toString()));
        leaseRepository.findActiveLease(lease.getUnitId()).ifPresent(other -> {
            if (!other.getId().equals(leaseId))
                throw new IllegalStateException("The unit already has another active lease. End it before this one starts.");
        });
        startLease(tenantId, lease, unit);
    }

    @Transactional
    public LeaseResponse terminateLease(TenantId tenantId, UUID leaseId, String reason) { return terminateLease(tenantId, leaseId, reason, true); }

    /** recordHistory is false when the lifecycle makes the move, because it writes the history row itself with the evidence. */
    @Transactional
    public LeaseResponse terminateLease(TenantId tenantId, UUID leaseId, String reason, boolean recordHistory) {
        Lease lease = leaseRepository.findActiveById(tenantId, leaseId)
                .orElseThrow(() -> new ResourceNotFoundException("Lease", leaseId.toString()));

        String was = lease.getStatus();
        lease.terminate(reason);
        leaseRepository.save(lease);
        if (recordHistory) leaseHistory.record(tenantId, leaseId, was, "TERMINATED", reason, null, currentUser(), "TERMINATE");

        unitRepository.findActiveById(tenantId, lease.getUnitId()).ifPresent(unit -> {
            unit.vacate();
            unitRepository.save(unit);
        });

        if (lease.getLesseeEmail() != null && !lease.getLesseeEmail().isBlank()) {
            afterCommit(() -> emailService.send(
                    lease.getLesseeEmail(),
                    "Lease termination notice",
                    EmailTemplates.leaseTerminated(lease.getLesseeName(), reason)));
        }

        return toLeaseResponse(lease);
    }

    // ── Payments ──────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Page<PaymentResponse> getPayments(TenantId tenantId, UUID leaseId, Pageable pageable) {
        leaseRepository.findActiveById(tenantId, leaseId)
                .orElseThrow(() -> new ResourceNotFoundException("Lease", leaseId.toString()));
        return paymentRepository.findByLease(leaseId, pageable).map(this::toPaymentResponse);
    }

    @Transactional(readOnly = true)
    public List<PaymentResponse> getOutstandingPayments(TenantId tenantId) {
        // Arrears are charges past their due date (plus the grace days); next month's rent is not arrears (R-ARR-02).
        int grace = ledger.settings(tenantId).graceDays();
        LocalDate today = LocalDate.now();
        List<UUID> only = scope.allowed(tenantId);
        return (only.isEmpty() ? paymentRepository.findOutstanding(tenantId) : paymentRepository.findOutstandingIn(tenantId, only)).stream()
                .filter(p -> RentEngine.overdue(p.getDueDate(), grace, today))
                .map(this::toPaymentResponse).toList();
    }

    @Transactional
    public PaymentResponse createPaymentRecord(TenantId tenantId, UUID leaseId,
                                               CreatePaymentRequest req) {
        leaseRepository.findActiveById(tenantId, leaseId)
                .orElseThrow(() -> new ResourceNotFoundException("Lease", leaseId.toString()));

        String exists = "Payment record already exists for " + req.periodYear() + "/" + req.periodMonth();
        paymentRepository.findByPeriod(leaseId, req.periodYear(), req.periodMonth())
                .ifPresent(existing -> { throw new IllegalArgumentException(exists); });

        // The rent charge goes into the lease ledger (which posts the journal, with VAT on standard-rated leases) and the monthly
        // row the screens read is written from it. The amount is the rent before VAT.
        UUID chargeId = ledger.postCharge(tenantId, ledger.lease(tenantId, leaseId), "RENT",
                "Rent " + req.periodYear() + "-" + String.format("%02d", req.periodMonth()), req.periodYear(), req.periodMonth(),
                req.dueDate(), req.amountDue(), null, null, currentUser(), req.notes());
        if (chargeId == null) throw new IllegalArgumentException(exists);
        return ledger.paymentForCharge(tenantId, leaseId, chargeId);
    }

    @Transactional
    public PaymentResponse recordPayment(TenantId tenantId, UUID leaseId,
                                         UUID paymentId, RecordPaymentRequest req) {
        Lease lease = leaseRepository.findActiveById(tenantId, leaseId)
                .orElseThrow(() -> new ResourceNotFoundException("Lease", leaseId.toString()));

        // The payment must belong to THIS landlord and THIS lease; an id from anywhere else is "not found".
        LedgerService.LegacyPayment current = ledger.legacyPayment(tenantId, leaseId, paymentId);
        PaymentResponse before = current.response();

        String problem = PropertyRules.paymentProblem(before.status(), before.balance(), req.amountPaid(), req.paidDate(), LocalDate.now());
        if (problem != null)
            throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "PAYMENT_NOT_ALLOWED");

        // The receipt is allocated to this month first, and posts one journal into the bank account chosen.
        ledger.receive(tenantId, leaseId, req.amountPaid(), req.paidDate(), req.paymentMethod(), req.reference(),
                req.bankAccountId(), current.chargeId(), currentUser());
        PaymentResponse after = ledger.legacyPayment(tenantId, leaseId, paymentId).response();

        log.info("Payment recorded lease={} amount={} status={}", leaseId, req.amountPaid(), after.status());

        if ("PAID".equals(after.status()) && lease.getLesseeEmail() != null) {
            final String period = monthName(after.periodMonth()) + " " + after.periodYear();
            afterCommit(() -> emailService.send(
                    lease.getLesseeEmail(),
                    "Payment receipt — " + period,
                    EmailTemplates.rentReceipt(
                            lease.getLesseeName(),
                            req.amountPaid().toString(),
                            period,
                            req.paidDate().toString(),
                            req.reference())));
        }

        return after;
    }

    private UUID currentUser() {
        try { return za.co.handyflow.platform.shared.TenantContext.getCurrentUserId(); } catch (RuntimeException e) { return null; }
    }

    /** Commercial lettings by a VAT vendor are standard-rated, dwellings are exempt (R-VAT-01/02). Staff can set it on the request. */
    private String vatFor(Unit unit, String requested) {
        if (requested != null && !requested.isBlank()) return requested.trim().toUpperCase();
        return unit.getProperty() != null && PropertyRules.isCommercial(unit.getProperty().getPropertyType()) ? "STANDARD" : "EXEMPT";
    }

    /** Runs the action after the surrounding transaction has committed (at once when there is none). A failure is logged, never thrown. */
    private void afterCommit(Runnable action) {
        Runnable safe = () -> {
            try { action.run(); } catch (Exception e) { log.error("[Property] Email after commit failed: {}", e.getMessage(), e); }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override public void afterCommit() { safe.run(); }
            });
        } else {
            safe.run();
        }
    }

    // ── Inspections ───────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Page<InspectionResponse> getInspections(TenantId tenantId, UUID unitId, Pageable pageable) {
        unitRepository.findActiveById(tenantId, unitId)
                .orElseThrow(() -> new ResourceNotFoundException("Unit", unitId.toString()));
        return inspectionRepository.findByUnit(unitId, pageable).map(this::toInspectionResponse);
    }

    @Transactional
    public InspectionResponse createInspection(TenantId tenantId, UUID unitId,
                                               CreateInspectionRequest req) {
        unitRepository.findActiveById(tenantId, unitId)
                .orElseThrow(() -> new ResourceNotFoundException("Unit", unitId.toString()));

        // A lease named on the inspection must be this landlord's, and must be a lease of this very unit.
        if (req.leaseId() != null) {
            Lease forInspection = leaseRepository.findActiveById(tenantId, req.leaseId())
                    .orElseThrow(() -> new ResourceNotFoundException("Lease", req.leaseId().toString()));
            if (!unitId.equals(forInspection.getUnitId()))
                throw new HandyFlowException("That lease is not for this unit.", HttpStatus.BAD_REQUEST, "LEASE_UNIT_MISMATCH");
        }

        Inspection inspection = Inspection.create(tenantId, unitId, req.leaseId(),
                req.type(), req.inspectedAt(), req.inspectedBy(),
                req.overallCondition(), req.notes(), req.items());
        inspectionRepository.save(inspection);
        return toInspectionResponse(inspection);
    }

    // ── Lease lifecycle ───────────────────────────────────────────────────────

    @Transactional
    public LeaseResponse updateLease(TenantId tenantId, UUID leaseId, UpdateLeaseRequest req) {
        Lease lease = leaseRepository.findActiveById(tenantId, leaseId)
                .orElseThrow(() -> new ResourceNotFoundException("Lease", leaseId.toString()));
        if (!lease.isActive() && !(workflow.enabled(tenantId) && "DRAFT".equals(lease.getStatus())))
            throw new HandyFlowException("Only active leases can be updated",
                    HttpStatus.BAD_REQUEST, "LEASE_NOT_ACTIVE");
        String datesProblem = PropertyRules.leaseDatesProblem(lease.getStartDate(), req.endDate());
        if (datesProblem != null)
            throw new HandyFlowException(datesProblem, HttpStatus.BAD_REQUEST, "INVALID_LEASE_DATES");
        BigDecimal rentBefore = lease.getMonthlyRent();
        lease.updateTerms(req.monthlyRent(), req.endDate(),
                req.paymentDay(), req.escalationRate(), req.notes());
        if (req.vatTreatment() != null && !req.vatTreatment().isBlank()) lease.setVatTreatment(req.vatTreatment().trim().toUpperCase());
        leaseRepository.saveAndFlush(lease);
        // A new rent applies from this month if it has not been charged yet, otherwise from next month; posted charges never change.
        if (lease.isActive() && req.monthlyRent() != null && req.monthlyRent().compareTo(rentBefore) != 0)
            ledger.recordRentChange(tenantId, leaseId, lease.getMonthlyRent(), LocalDate.now(), "MANUAL");
        return toLeaseResponse(lease);
    }

    @Transactional
    public LeaseResponse renewLease(TenantId tenantId, UUID leaseId, RenewLeaseRequest req) {
        Lease lease = leaseRepository.findActiveById(tenantId, leaseId)
                .orElseThrow(() -> new ResourceNotFoundException("Lease", leaseId.toString()));
        if ("TERMINATED".equals(lease.getStatus()))
            throw new HandyFlowException("Terminated leases cannot be renewed. Create a new lease instead.",
                    HttpStatus.BAD_REQUEST, "LEASE_TERMINATED");
        if (workflow.enabled(tenantId) && !lease.isActive())
            throw new HandyFlowException("Only a running lease can be renewed. For a lease that has ended, create a new lease for the tenant.",
                    HttpStatus.BAD_REQUEST, "LEASE_NOT_RUNNING");

        String renewalProblem = PropertyRules.renewalProblem(lease.getEndDate(), req.newEndDate(), LocalDate.now());
        if (renewalProblem != null)
            throw new HandyFlowException(renewalProblem, HttpStatus.BAD_REQUEST, "INVALID_RENEWAL");

        BigDecimal newRent = req.newMonthlyRent();
        if (newRent == null && lease.getEscalationRate() != null
                && lease.getEscalationRate().compareTo(BigDecimal.ZERO) > 0) {
            newRent = lease.getMonthlyRent()
                    .multiply(BigDecimal.ONE.add(
                            lease.getEscalationRate().divide(new BigDecimal("100"), 6, RoundingMode.HALF_UP)))
                    .setScale(2, RoundingMode.HALF_UP);
        }

        BigDecimal rentBeforeRenewal = lease.getMonthlyRent();
        String wasLifecycle = leaseHistory.lifecycleOf(tenantId, leaseId);
        lease.renew(req.newEndDate(), newRent, req.newEscalationRate());
        leaseRepository.saveAndFlush(lease);
        leaseHistory.clearStage(tenantId, leaseId);
        leaseHistory.record(tenantId, leaseId, wasLifecycle, "ACTIVE", "Renewed to " + req.newEndDate(), null, currentUser(), "RENEW");
        if (lease.getMonthlyRent().compareTo(rentBeforeRenewal) != 0)
            ledger.recordRentChange(tenantId, leaseId, lease.getMonthlyRent(), LocalDate.now(), "RENEWAL");

        unitRepository.findActiveById(tenantId, lease.getUnitId()).ifPresent(unit -> {
            if (!unit.isOccupied()) { unit.occupy(); unitRepository.save(unit); }
        });

        if (lease.getLesseeEmail() != null) {
            final BigDecimal rentShown = newRent != null ? newRent : lease.getMonthlyRent();
            afterCommit(() -> emailService.send(
                    lease.getLesseeEmail(),
                    "Your lease has been renewed",
                    EmailTemplates.leaseRenewed(
                            lease.getLesseeName(),
                            req.newEndDate().toString(),
                            rentShown.toString())));
        }

        log.info("Renewed lease={} new end={} new rent={}", leaseId, req.newEndDate(), newRent);
        return toLeaseResponse(lease);
    }

    @Transactional
    public LeaseResponse escalateLease(TenantId tenantId, UUID leaseId, EscalateLeaseRequest req) {
        Lease lease = leaseRepository.findActiveById(tenantId, leaseId)
                .orElseThrow(() -> new ResourceNotFoundException("Lease", leaseId.toString()));
        if (!lease.isActive())
            throw new HandyFlowException("Only active leases can be escalated",
                    HttpStatus.BAD_REQUEST, "LEASE_NOT_ACTIVE");

        BigDecimal oldRent = lease.getMonthlyRent();

        if (req.newMonthlyRent() != null) {
            if (req.newMonthlyRent().signum() <= 0)
                throw new HandyFlowException("The new rent must be more than zero.", HttpStatus.BAD_REQUEST, "INVALID_RENT");
            lease.setMonthlyRent(req.newMonthlyRent());
        } else if (req.escalationPercent() != null) {
            BigDecimal newRent = lease.applyEscalation(req.escalationPercent());
            log.info("Escalated lease={} from R{} to R{} ({}%)", leaseId, oldRent, newRent, req.escalationPercent());
        } else {
            throw new HandyFlowException("Provide either escalationPercent or newMonthlyRent",
                    HttpStatus.BAD_REQUEST, "MISSING_ESCALATION");
        }

        leaseRepository.saveAndFlush(lease);
        // The new rent starts on the first of next month, as the notice says; charges already posted do not change.
        ledger.recordTerm(tenantId, leaseId, LocalDate.now().plusMonths(1).withDayOfMonth(1), lease.getMonthlyRent(), "MANUAL");

        if (lease.getLesseeEmail() != null) {
            afterCommit(() -> emailService.send(
                    lease.getLesseeEmail(),
                    "Rent escalation notice",
                    EmailTemplates.rentEscalation(
                            lease.getLesseeName(),
                            oldRent.toString(),
                            lease.getMonthlyRent().toString(),
                            LocalDate.now().plusMonths(1).withDayOfMonth(1).toString())));
        }

        return toLeaseResponse(lease);
    }

    // ── Mappers ───────────────────────────────────────────────────────────────

    private PropertyResponse toPropertyResponse(Property p, List<UnitResponse> units) {
        long vacant   = units.stream().filter(u -> "VACANT".equals(u.status())).count();
        long occupied = units.stream().filter(u -> "OCCUPIED".equals(u.status())).count();
        return toPropertyResponse(p, units, units.size(), vacant, occupied);
    }

    private PropertyResponse toPropertyResponse(Property p, List<UnitResponse> units,
                                                long total, long vacant, long occupied) {
        return new PropertyResponse(p.getId(), p.getName(), p.getPropertyType(), p.getAddress(),
                p.getDescription(), p.getCustomerId(), p.getPurchasePrice(), p.getMarketValue(),
                (int) total, vacant, occupied, units, p.getCreatedAt());
    }

    private UnitResponse toUnitResponse(Unit u) {
        return new UnitResponse(u.getId(), u.getProperty().getId(), u.getUnitNumber(),
                u.getUnitType(), u.getFloorNumber(), u.getSizeSqm(), u.getBaseRent(),
                u.getDepositAmount(), u.getStatus(), u.isFurnished(), u.getAmenities(),
                u.getNotes(), u.getCreatedAt());
    }

    private LeaseResponse toLeaseResponse(Lease l) {
        return new LeaseResponse(l.getId(), l.getUnitId(), l.getCustomerId(),
                l.getLesseeName(), l.getLesseeEmail(), l.getLesseePhone(),
                l.getStartDate(), l.getEndDate(), l.getMonthlyRent(), l.getDepositAmount(),
                l.isDepositPaid(), l.getPaymentDay(), l.getEscalationRate(), l.getStatus(),
                l.isMonthToMonth(), l.isExpiringSoon(), l.getCreatedAt(), l.getVatTreatment());
    }

    private PaymentResponse toPaymentResponse(LeasePayment p) {
        return new PaymentResponse(p.getId(), p.getLeaseId(), p.getPeriodYear(), p.getPeriodMonth(),
                p.getAmountDue(), p.getAmountPaid(), p.getBalance(), p.getDueDate(), p.getPaidDate(),
                p.getPaymentMethod(), p.getReference(), p.getStatus(), p.getCreatedAt());
    }

    private InspectionResponse toInspectionResponse(Inspection i) {
        return new InspectionResponse(i.getId(), i.getUnitId(), i.getLeaseId(), i.getType(),
                i.getInspectedAt(), i.getInspectedBy(), i.getOverallCondition(),
                i.getNotes(), i.getItems(), i.getCreatedAt());
    }

    private static String monthName(int m) {
        return java.time.Month.of(m).getDisplayName(
                java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH);
    }
}