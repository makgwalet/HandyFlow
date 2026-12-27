// security/application/internal/PatrolRoundService.java

package za.co.handyflow.platform.security.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.security.domain.model.*;
import za.co.handyflow.platform.security.domain.repository.*;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * PatrolRoundService — generates and manages patrol rounds for shifts.
 *
 * Two responsibilities:
 *
 * 1. GENERATION (called when a shift goes ACTIVE):
 *    For each PatrolRoute configured for the site, generate PatrolRound rows
 *    representing the expected patrol windows for the entire shift duration.
 *    e.g. 12-hour shift, 120-minute interval → 6 rounds generated upfront.
 *
 * 2. SCAN ROUTING (called from CheckpointScanService):
 *    When a guard scans a checkpoint, find the active PatrolRound and
 *    link the scan to it.  Detect OFF_SCHEDULE rounds (scan arrived too
 *    early relative to the previous round's completion).
 *
 * 3. MISSED ROUND DETECTION (scheduler, every 5 minutes):
 *    Rounds whose expectedEndAt has passed and status is still EXPECTED
 *    get marked MISSED and trigger a supervisor alert.
 *
 * WHY generate rounds upfront rather than on-demand?
 * The supervisor dashboard needs to show "Round 3 of 6 — due at 12:00"
 * before the guard starts it.  An on-demand model would only show the
 * round after the guard starts scanning.  Upfront generation also lets
 * the MISSED detection scheduler work without scanning history.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PatrolRoundService {

    /** Lease so only one app instance sweeps at a time (optional so hand-built instances in tests keep working). */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private SecurityJobRunner jobs;

    /** Used only when a round's route cannot be found. */
    private static final int DEFAULT_TOLERANCE_MINUTES = 20;

    private final PatrolRouteRepository    routeRepository;
    private final PatrolRoundRepository    roundRepository;
    private final CheckpointLogRepository  logRepository;
    private final SiteRepository           siteRepository;

    /** Optional so the service still builds without push (tests, installs with push off). Never throws. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private GuardPushService push;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private ShiftRepository shiftRepository;
    private final CheckpointRepository     checkpointRepository;

    // ── Round Generation ───────────────────────────────────────────────────────

    /**
     * Generates PatrolRound rows for a newly-started shift.
     * Called by DeviceSessionService.openSession() after shift.start().
     */
    @Transactional
    public List<PatrolRound> generateRoundsForShift(TenantId tenantId, Shift shift) {
        List<PatrolRoute> routes = routeRepository.findActiveBySite(
                tenantId, shift.getSiteId());

        if (routes.isEmpty()) {
            log.debug("[Security] No patrol routes for site={} — no rounds generated",
                    shift.getSiteId());
            return List.of();
        }

        List<PatrolRound> generated = new ArrayList<>();
        long shiftMinutes = Duration.between(shift.getStartAt(), shift.getEndAt()).toMinutes();

        for (PatrolRoute route : routes) {
            int expectedRounds = route.expectedRoundsForShift(shiftMinutes);
            if (expectedRounds <= 0) continue;

            // Only checkpoints that are switched on can be scanned, so only they count towards completing a round.
            int checkpointCount = activeCheckpointCount(route);
            if (checkpointCount == 0) {
                log.warn("[Security] Route={} has no active checkpoints — no rounds generated for shift={}", route.getId(), shift.getId());
                continue;
            }

            for (int i = 1; i <= expectedRounds; i++) {
                Instant expectedStart = shift.getStartAt()
                        .plus((long) route.getIntervalMinutes() * (i - 1), ChronoUnit.MINUTES);
                Instant expectedEnd = expectedStart
                        .plus(route.getIntervalMinutes(), ChronoUnit.MINUTES)
                        .minus(route.getToleranceMinutes(), ChronoUnit.MINUTES);

                PatrolRound round = PatrolRound.create(
                        tenantId, shift.getSiteId(), shift.getId(),
                        route.getId(), i, expectedStart, expectedEnd,
                        checkpointCount);
                generated.add(roundRepository.save(round));
            }

            log.info("[Security] Generated {} rounds for route={} shift={}",
                    expectedRounds, route.getId(), shift.getId());
        }

        return generated;
    }

    private int activeCheckpointCount(PatrolRoute route) {
        List<UUID> ids = route.getCheckpoints().stream().map(PatrolRouteCheckpoint::getCheckpointId).toList();
        if (ids.isEmpty()) return 0;
        return (int) checkpointRepository.findAllById(ids).stream().filter(Checkpoint::isActive).count();
    }

    // ── Scan Routing ───────────────────────────────────────────────────────────

    /**
     * Links a checkpoint scan to the appropriate patrol round and detects
     * OFF_SCHEDULE scans (Part 6.6 — front-loading fraud detection).
     *
     * Called from CheckpointScanService after a scan is validated and saved.
     * Returns the matched round ID (null if no route is configured for the site).
     *
     * OFF_SCHEDULE logic:
     *   If the previous round was completed less than (intervalMinutes - toleranceMinutes)
     *   ago, the new round started too early — flag it OFF_SCHEDULE.
     *   This catches front-loading: all 6 rounds completed in the first 90 minutes
     *   of a 12-hour shift would have rounds 2-6 flagged OFF_SCHEDULE.
     */
    @Transactional
    public Optional<UUID> routeScanToRound(UUID shiftId, UUID checkpointId) {
        Optional<PatrolRound> currentRound = currentRoundFor(shiftId, checkpointId);
        if (currentRound.isEmpty()) return Optional.empty();

        PatrolRound round = currentRound.get();

        // A repeat scan of the same checkpoint in the same round is linked to it but does not count again, so one
        // checkpoint scanned many times cannot complete a round.
        if (logRepository.existsByRoundIdAndCheckpointId(round.getId(), checkpointId)) {
            return Optional.of(round.getId());
        }

        // OFF_SCHEDULE check: did this round start too soon after the previous one?
        boolean isOffSchedule = false;
        String offScheduleReason = null;

        if (round.getRoundNumber() > 1) {
            // The previous round of the SAME route: round numbers run per route, so two routes at one site each have a
            // round 2 and comparing across routes would mix them up.
            Optional<PatrolRound> prevRound = roundRepository.findByShift(shiftId).stream()
                    .filter(r -> Objects.equals(r.getRouteId(), round.getRouteId()))
                    .filter(r -> r.getRoundNumber() == round.getRoundNumber() - 1)
                    .findFirst();

            if (prevRound.isPresent() && prevRound.get().getCompletedAt() != null) {
                long minutesSincePrev = ChronoUnit.MINUTES.between(
                        prevRound.get().getCompletedAt(), Instant.now());

                // Interval approximated from the two rounds' expected starts; the allowed early margin is the route's own
                // tolerance (20 minutes only when the route cannot be found).
                long expectedInterval = ChronoUnit.MINUTES.between(
                        prevRound.get().getExpectedStartAt(),
                        round.getExpectedStartAt());
                long minimumInterval = minimumIntervalMinutes(expectedInterval, toleranceFor(round.getRouteId()));

                if (minutesSincePrev < minimumInterval) {
                    isOffSchedule = true;
                    offScheduleReason = String.format(
                            "Round %d started %d min after round %d (minimum: %d min)",
                            round.getRoundNumber(), minutesSincePrev,
                            prevRound.get().getRoundNumber(), minimumInterval);
                    log.warn("[Security] OFF_SCHEDULE round detected shiftId={} round={}: {}",
                            shiftId, round.getRoundNumber(), offScheduleReason);
                }
            }
        }

        round.recordScan(isOffSchedule, offScheduleReason);
        roundRepository.save(round);

        return Optional.of(round.getId());
    }

    private int toleranceFor(UUID routeId) {
        if (routeId == null) return DEFAULT_TOLERANCE_MINUTES;
        return routeRepository.findById(routeId).map(PatrolRoute::getToleranceMinutes).orElse(DEFAULT_TOLERANCE_MINUTES);
    }

    /** The shortest gap allowed between two rounds of a route: its interval less its tolerance, never below zero. */
    static long minimumIntervalMinutes(long expectedIntervalMinutes, int toleranceMinutes) {
        return Math.max(0, expectedIntervalMinutes - toleranceMinutes);
    }

    /**
     * The earliest unfinished round of this shift whose route includes the checkpoint. A scan of a checkpoint that is on
     * none of the shift's open routes belongs to no round. (Rounds generated without a route accept any checkpoint.)
     */
    Optional<PatrolRound> currentRoundFor(UUID shiftId, UUID checkpointId) {
        for (PatrolRound r : roundRepository.findByShift(shiftId)) {
            if (r.getStatus() != PatrolRound.RoundStatus.EXPECTED && r.getStatus() != PatrolRound.RoundStatus.IN_PROGRESS) continue;
            if (r.getRouteId() == null) return Optional.of(r);
            Optional<PatrolRoute> route = routeRepository.findById(r.getRouteId());
            if (route.isEmpty() || route.get().getCheckpoints().stream().anyMatch(c -> checkpointId.equals(c.getCheckpointId()))) {
                return Optional.of(r);
            }
        }
        return Optional.empty();
    }

    // ── Missed Round Detection (scheduler) ─────────────────────────────────────

    /**
     * Runs every 5 minutes — marks overdue EXPECTED rounds as MISSED.
     * Same cron as NoShowAlertScheduler (co-located in the same 5-minute window).
     */
    @Scheduled(cron = "0 */5 * * * *", zone = "Africa/Johannesburg")
    public void detectMissedRounds() {
        SecurityJobRunner.exclusively(jobs, "security-patrol-missed-rounds", java.time.Duration.ofMinutes(4),
                () -> SecurityJobRunner.tx(jobs, false, this::detectMissedRoundsNow));   // the transaction begins once the lease is held
    }

    private void detectMissedRoundsNow() {
        // Get all tenants with active sites
        List<UUID> tenantIds = siteRepository.findDistinctActiveTenantIds();

        int totalMissed = 0;
        for (UUID tenantId : tenantIds) {
            List<PatrolRound> overdue = roundRepository.findOverdueExpected(
                    TenantId.of(tenantId));
            for (PatrolRound round : overdue) {
                round.markMissed();
                roundRepository.save(round);
                totalMissed++;
                log.warn("[Security] MISSED round shiftId={} round={} expectedStart={}",
                        round.getShiftId(), round.getRoundNumber(), round.getExpectedStartAt());
            }
            alertMissed(TenantId.of(tenantId), overdue);
        }

        if (totalMissed > 0) {
            log.info("[Security] Marked {} rounds as MISSED", totalMissed);
        }

        // Started but not finished by the end of their window: PARTIAL.
        int totalPartial = 0;
        for (UUID tenantId : tenantIds) {
            for (PatrolRound round : roundRepository.findOverdueInProgress(TenantId.of(tenantId))) {
                round.markPartial();
                roundRepository.save(round);
                totalPartial++;
            }
        }
        if (totalPartial > 0) {
            log.info("[Security] Marked {} rounds as PARTIAL", totalPartial);
        }
    }

    /**
     * One message per shift per run, however many rounds were just marked missed: the guard on that shift, and the site
     * supervisors on duty there. Plain wording, no blame; the supervisor overview has the detail.
     */
    private void alertMissed(TenantId tenantId, List<PatrolRound> missed) {
        if (push == null || missed.isEmpty()) return;
        java.util.Map<UUID, List<PatrolRound>> byShift = new java.util.LinkedHashMap<>();
        missed.forEach(r -> byShift.computeIfAbsent(r.getShiftId(), k -> new java.util.ArrayList<>()).add(r));
        byShift.forEach((shiftId, rounds) -> {
            try {
                UUID siteId = rounds.get(0).getSiteId();
                String what = rounds.size() == 1 ? "A patrol round was" : rounds.size() + " patrol rounds were";
                UUID guardId = shiftRepository == null || shiftId == null ? null
                        : shiftRepository.findById(shiftId).map(Shift::getGuardId).orElse(null);
                if (guardId != null) {
                    push.notifyGuard(tenantId, guardId, "Patrol round missed",
                            what + " missed. Start the next round when you can.", java.util.Map.of("screen", "Patrol"));
                }
                String site = siteRepository.findActiveById(tenantId, siteId).map(Site::getName).orElse("your site");
                push.notifyOnDutyAt(tenantId, siteId, true, guardId, "Patrol round missed",
                        what + " missed at " + site + ".", java.util.Map.of("screen", "Supervisor"));
            } catch (Exception e) {
                log.warn("[Security] Could not alert for missed rounds shift={}: {}", shiftId, e.toString());
            }
        });
    }

    // ── Query ──────────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<PatrolRound> getRoundsForShift(UUID shiftId) {
        return roundRepository.findByShift(shiftId);
    }

    /** For requests that carry a shift id from outside (the supervisor endpoint): only this tenant's rounds, so another tenant's shift id returns nothing. */
    @Transactional(readOnly = true)
    public List<PatrolRound> getRoundsForShift(TenantId tenantId, UUID shiftId) {
        return roundRepository.findByTenantAndShift(tenantId, shiftId);
    }

    // ── Route CRUD ─────────────────────────────────────────────────────────────

    @Transactional
    public PatrolRoute createRoute(TenantId tenantId, UUID siteId, String name,
                                   int intervalMinutes, int toleranceMinutes) {
        PatrolRoute route = PatrolRoute.create(tenantId, siteId, name,
                intervalMinutes, toleranceMinutes);
        return routeRepository.save(route);
    }

    /**
     * Adds a checkpoint to a route. Both must belong to the caller's company: a route or checkpoint of another company looks like it does not exist.
     * (Before 0781 this looked the route up by id alone, so a user with the whole company in scope could change another company's route.)
     */
    @Transactional
    public void addCheckpointToRoute(TenantId tenantId, UUID routeId, UUID checkpointId, int sequence) {
        PatrolRoute route = routeRepository.findById(routeId)
                .filter(r -> tenantId.equals(r.getTenantId()))
                .orElseThrow(() -> new za.co.handyflow.platform.shared
                        .ResourceNotFoundException("PatrolRoute", routeId.toString()));
        checkpointRepository.findById(checkpointId)
                .filter(c -> tenantId.equals(c.getTenantId()))
                .orElseThrow(() -> new za.co.handyflow.platform.shared
                        .ResourceNotFoundException("Checkpoint", checkpointId.toString()));
        PatrolRouteCheckpoint rcp = PatrolRouteCheckpoint.create(
                routeId, checkpointId, sequence);
        route.getCheckpoints().add(rcp);
        routeRepository.save(route);
    }

    @Transactional
    public List<PatrolRoute> getRoutesForSite(TenantId tenantId, UUID siteId) {
        return routeRepository.findActiveBySite(tenantId, siteId);
    }
}