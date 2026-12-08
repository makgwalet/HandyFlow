package za.co.handyflow.platform.fleet.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.fleet.domain.model.Driver;
import za.co.handyflow.platform.fleet.domain.model.Fine;
import za.co.handyflow.platform.fleet.domain.model.FineStatus;
import za.co.handyflow.platform.fleet.domain.model.Trip;
import za.co.handyflow.platform.fleet.domain.model.Vehicle;
import za.co.handyflow.platform.fleet.domain.repository.DriverRepository;
import za.co.handyflow.platform.fleet.domain.repository.FineRepository;
import za.co.handyflow.platform.fleet.domain.repository.TripRepository;
import za.co.handyflow.platform.fleet.domain.repository.VehicleRepository;
import za.co.handyflow.platform.fleet.dto.CreateFineRequest;
import za.co.handyflow.platform.fleet.dto.FineActionRequests;
import za.co.handyflow.platform.fleet.dto.FineResponse;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

/** Fines and AARTO notices: capture, find the driver, nominate, pay, cancel, and whether the driver repays. */
@Slf4j
@Service
@RequiredArgsConstructor
public class FineService {

    private static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");

    private final FineRepository fineRepository;
    private final VehicleRepository vehicleRepository;
    private final DriverRepository driverRepository;
    private final TripRepository tripRepository;

    /** Optional, so tests and wiring are unchanged. When present, a nominated driver is told by company email. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.invoicing.application.CustomerNoticeFacade notices;

    @Transactional
    public FineResponse capture(TenantId tenantId, UUID userId, CreateFineRequest req) {
        Vehicle vehicle = vehicleRepository.findActiveById(tenantId, req.vehicleId())
                .orElseThrow(() -> new ResourceNotFoundException("Vehicle", req.vehicleId().toString()));
        String problem = FineRules.problem(req.noticeNumber(), req.offence(), req.offenceAt(), Instant.now(), req.penaltyAmount(),
                req.discountedAmount(), null, req.servedOn(), LocalDate.now(SAST));
        if (problem != null) throw new IllegalArgumentException(problem);
        if (fineRepository.existsByNotice(tenantId, req.noticeNumber().trim())) {
            throw new IllegalArgumentException("Notice " + req.noticeNumber().trim() + " is already on file.");
        }

        UUID driverId = null; String driverName = null, source = "NONE";
        if (req.driverId() != null) {
            Driver d = activeDriver(tenantId, req.driverId());
            driverId = d.getId(); driverName = d.getFullName(); source = "MANUAL";
        } else {
            List<Trip> trips = tripRepository.findCovering(vehicle.getId(), req.offenceAt());
            var match = FineRules.identifyDriver(trips.stream()
                    .map(t -> new FineRules.TripSpan(t.getDriverId(), t.getDriverName(), t.getStartAt(), t.getEndAt())).toList(), req.offenceAt());
            if (match.isPresent()) { driverId = match.get().driverId(); driverName = match.get().driverName(); source = "TRIP"; }
        }
        Fine fine = Fine.capture(tenantId, vehicle.getId(), vehicle.getRegistration(), driverId, driverName, source,
                req.noticeNumber(), blank(req.authority()), req.aarto() == null || req.aarto(), req.offence(), req.offenceAt(),
                blank(req.location()), req.penaltyAmount(), req.discountedAmount(), req.servedOn(), blank(req.notes()), userId);
        fineRepository.save(fine);
        return toResponse(fine);
    }

    @Transactional(readOnly = true)
    public Page<FineResponse> list(TenantId tenantId, FineStatus status, UUID vehicleId, UUID driverId, int page, int size) {
        return fineRepository.search(tenantId, status, vehicleId, driverId, PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 200)))
                .map(this::toResponse);
    }

    @Transactional(readOnly = true)
    public FineResponse get(TenantId tenantId, UUID id) { return toResponse(find(tenantId, id)); }

    @Transactional
    public FineResponse assignDriver(TenantId tenantId, UUID id, FineActionRequests.AssignDriver req) {
        Fine f = find(tenantId, id);
        Driver d = activeDriver(tenantId, req.driverId());
        f.assignDriver(d.getId(), d.getFullName());
        return toResponse(fineRepository.save(f));
    }

    @Transactional
    public FineResponse nominate(TenantId tenantId, UUID id, FineActionRequests.Nominate req) {
        Fine f = find(tenantId, id);
        if (!f.isAarto()) throw new IllegalArgumentException("Only an AARTO notice can be nominated to a driver. For other fines, pay and recover from the driver.");
        Driver d = activeDriver(tenantId, req.driverId());
        f.nominate(d.getId(), d.getFullName(), req.nominatedOn() != null ? req.nominatedOn() : LocalDate.now(SAST), blank(req.reference()));
        fineRepository.save(f);
        tellDriver(tenantId, f, d);
        return toResponse(f);
    }

    @Transactional
    public FineResponse lodgeRepresentation(TenantId tenantId, UUID id) {
        Fine f = find(tenantId, id);
        f.lodgeRepresentation();
        return toResponse(fineRepository.save(f));
    }

    @Transactional
    public FineResponse reopen(TenantId tenantId, UUID id) {
        Fine f = find(tenantId, id);
        f.reopen();
        return toResponse(fineRepository.save(f));
    }

    @Transactional
    public FineResponse moveStage(TenantId tenantId, UUID id, FineActionRequests.MoveStage req) {
        Fine f = find(tenantId, id);
        BigDecimal fees = req.fees() == null ? BigDecimal.ZERO : req.fees();
        if (fees.signum() < 0) throw new IllegalArgumentException("Fees cannot be negative.");
        LocalDate on = req.on() != null ? req.on() : LocalDate.now(SAST);
        if (on.isBefore(f.getServedOn())) throw new IllegalArgumentException("The date cannot be before the notice was served.");
        if (!f.isAarto()) throw new IllegalArgumentException("Only an AARTO notice has courtesy letter and enforcement order stages.");
        f.moveToStage(req.stage(), on, fees);
        return toResponse(fineRepository.save(f));
    }

    @Transactional
    public FineResponse pay(TenantId tenantId, UUID id, FineActionRequests.Pay req) {
        Fine f = find(tenantId, id);
        LocalDate on = req.paidOn() != null ? req.paidOn() : LocalDate.now(SAST);
        if (on.isAfter(LocalDate.now(SAST))) throw new IllegalArgumentException("The payment date cannot be in the future.");
        BigDecimal amount = req.amount() != null ? req.amount()
                : FineRules.amountDue(f.getStage(), f.getPenaltyAmount(), f.getDiscountedAmount(), f.getServedOn(), on, f.getAdditionalFees());
        if (amount.signum() <= 0) throw new IllegalArgumentException("Enter the amount paid.");
        f.pay(on, amount);
        return toResponse(fineRepository.save(f));
    }

    @Transactional
    public FineResponse cancel(TenantId tenantId, UUID id, FineActionRequests.Cancel req) {
        Fine f = find(tenantId, id);
        f.cancel(req.reason().trim());
        return toResponse(fineRepository.save(f));
    }

    @Transactional
    public FineResponse recovery(TenantId tenantId, UUID id, FineActionRequests.Recovery req) {
        Fine f = find(tenantId, id);
        if (req.recover() && f.getDriverId() == null) throw new IllegalArgumentException("Choose the driver before marking the fine as recoverable.");
        f.setRecovery(req.recover());
        if (req.recover() && req.recoveredAmount() != null) {
            if (req.recoveredAmount().signum() <= 0) throw new IllegalArgumentException("Enter the amount recovered.");
            f.recordRecovered(req.recoveredAmount(), req.recoveredOn() != null ? req.recoveredOn() : LocalDate.now(SAST));
        }
        return toResponse(fineRepository.save(f));
    }

    // ── helpers ──────────────────────────────────────────────────────────

    private Fine find(TenantId tenantId, UUID id) {
        return fineRepository.findOne(tenantId, id).orElseThrow(() -> new ResourceNotFoundException("Fine", id.toString()));
    }

    private Driver activeDriver(TenantId tenantId, UUID driverId) {
        return driverRepository.findActiveById(tenantId, driverId).orElseThrow(() -> new ResourceNotFoundException("Driver", driverId.toString()));
    }

    private void tellDriver(TenantId tenantId, Fine f, Driver d) {
        if (notices == null || !FleetEmails.looksLikeEmail(d.getEmail())) return;
        try {
            String company = notices.companyName(tenantId);
            if (company == null) return;
            var in = new FleetEmails.FineNoticeIn(company, d.getFirstName(), f.getNoticeNumber(), f.getRegistration(), f.getOffence(), f.getOffenceAt(),
                    f.getLocation(), f.getPenaltyAmount(), FineRules.dueBy(f.getStage(), f.getServedOn(), f.getStageChangedOn()), f.isRecoverFromDriver());
            notices.send(tenantId, d.getEmail().trim(), FleetEmails.fineNoticeSubject(in), FleetEmails.fineNotice(in));
        } catch (RuntimeException e) {
            log.warn("Fine nomination email not queued fine={}: {}", f.getId(), e.getMessage());
        }
    }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }

    FineResponse toResponse(Fine f) {
        LocalDate today = LocalDate.now(SAST);
        LocalDate dueBy = f.getStatus().isLive() ? FineRules.dueBy(f.getStage(), f.getServedOn(), f.getStageChangedOn()) : null;
        BigDecimal due = f.getStatus().isLive()
                ? FineRules.amountDue(f.getStage(), f.getPenaltyAmount(), f.getDiscountedAmount(), f.getServedOn(), today, f.getAdditionalFees()) : null;
        return new FineResponse(f.getId(), f.getVehicleId(), f.getRegistration(), f.getDriverId(), f.getDriverName(), f.getDriverSource(),
                f.getNoticeNumber(), f.getAuthority(), f.isAarto(), f.getOffence(), f.getOffenceAt(), f.getLocation(),
                f.getPenaltyAmount(), f.getDiscountedAmount(), f.getAdditionalFees(), f.getServedOn(),
                f.getStage().name(), f.getStatus().name(),
                dueBy, dueBy == null ? null : FineRules.daysLeft(dueBy, today), FineRules.urgency(dueBy, today).name(), due,
                f.getNominatedDriverId(), f.getNominatedName(), f.getNominatedOn(), f.getNominationReference(),
                f.getPaidOn(), f.getPaidAmount(), f.getCancelledReason(),
                f.isRecoverFromDriver(), f.getRecoveredAmount(), f.getRecoveredOn(),
                f.getStatus().next().stream().map(Enum::name).sorted().toList(), f.getNotes(), f.getCreatedAt());
    }
}
