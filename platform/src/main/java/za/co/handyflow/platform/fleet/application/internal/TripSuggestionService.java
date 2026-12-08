package za.co.handyflow.platform.fleet.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.fleet.domain.model.*;
import za.co.handyflow.platform.fleet.domain.repository.*;
import za.co.handyflow.platform.fleet.dto.TripSuggestionDtos;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Works trips out of tracker positions and offers them to the office. A suggestion is never a logbook entry until someone confirms it as
 * Business, Private or Commute, so kilometres nobody confirmed stay "unlogged".
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TripSuggestionService {

    private static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");

    private final TripSuggestionRepository suggestionRepository;
    private final TelematicsPositionRepository positionRepository;
    private final TelematicsSettingsRepository settingsRepository;
    private final VehicleRepository vehicleRepository;
    private final DriverRepository driverRepository;
    private final TripRepository tripRepository;

    /** Works out trips for every active vehicle of the company for one SAST day. Returns how many new suggestions were saved. */
    @Transactional
    public int deriveForDay(TenantId tenantId, LocalDate day) {
        Instant from = day.atStartOfDay(SAST).toInstant();
        Instant to = day.plusDays(1).atStartOfDay(SAST).toInstant();
        int saved = 0;
        for (Vehicle v : vehicleRepository.findAllNotDeleted(tenantId)) {
            List<TelematicsPosition> track = positionRepository.findTrack(v.getId(), from, to);
            if (track.size() < 2) continue;
            List<TripDerivationRules.Fix> fixes = track.stream().map(p -> new TripDerivationRules.Fix(
                    p.getRecordedAt(), p.getLatitude(), p.getLongitude(), p.getSpeedKph(), p.getOdometerKm(), p.getIgnitionOn())).toList();
            for (TripDerivationRules.Segment s : TripDerivationRules.derive(fixes, TripDerivationRules.Params.defaults())) {
                if (suggestionRepository.existsForStart(v.getId(), s.start())) continue;
                if (overlapsLoggedTrip(v.getId(), s)) continue;
                suggestionRepository.save(TripSuggestion.of(tenantId, v.getId(), v.getAssignedDriverId(), s));
                saved++;
            }
        }
        return saved;
    }

    @Transactional(readOnly = true)
    public Page<TripSuggestionDtos.Suggestion> list(TenantId tenantId, String status, int page, int size) {
        String wanted = status == null || status.isBlank() ? TripSuggestion.PENDING : status.toUpperCase(Locale.ROOT);
        Page<TripSuggestion> rows = suggestionRepository.findByStatus(tenantId, wanted, PageRequest.of(Math.max(0, page), Math.min(Math.max(1, size), 100)));
        Map<UUID, Vehicle> vehicles = vehicleRepository.findAllById(rows.stream().map(TripSuggestion::getVehicleId).distinct().toList())
                .stream().collect(Collectors.toMap(Vehicle::getId, Function.identity()));
        Map<UUID, String> drivers = driverNames(rows.stream().map(TripSuggestion::getDriverId).filter(Objects::nonNull).distinct().toList());
        return rows.map(s -> TripSuggestionDtos.Suggestion.of(s,
                vehicles.containsKey(s.getVehicleId()) ? vehicles.get(s.getVehicleId()).getRegistration() : null, drivers.get(s.getDriverId())));
    }

    @Transactional
    public TripSuggestionDtos.Suggestion confirm(TenantId tenantId, UUID userId, UUID id, TripSuggestionDtos.Confirm req) {
        TripSuggestion s = suggestionRepository.findByTenantAndId(tenantId, id)
                .orElseThrow(() -> new ResourceNotFoundException("Trip suggestion", id.toString()));
        if (!s.isPending()) throw new IllegalStateException("This suggested trip has already been " + s.getStatus().toLowerCase(Locale.ROOT) + ".");
        String type = TripTypeRules.require(req.tripType());
        Vehicle vehicle = vehicleRepository.findActiveById(tenantId, s.getVehicleId())
                .orElseThrow(() -> new ResourceNotFoundException("Vehicle", s.getVehicleId().toString()));
        boolean overlap = tripRepository.findCovering(s.getVehicleId(), s.getStartAt()).stream().anyMatch(t -> !"CANCELLED".equals(t.getStatus()))
                || tripRepository.findCovering(s.getVehicleId(), s.getEndAt()).stream().anyMatch(t -> !"CANCELLED".equals(t.getStatus()));
        if (overlap) throw new IllegalStateException("A logbook trip already covers part of this time on " + vehicle.getRegistration() + ". Dismiss this suggestion instead.");

        UUID driverId = req.driverId() != null ? req.driverId() : s.getDriverId();
        String driverName = null;
        if (driverId != null) {
            Driver d = driverRepository.findActiveById(tenantId, driverId)
                    .orElseThrow(() -> new ResourceNotFoundException("Driver", driverId.toString()));
            driverName = d.getFullName();
        }
        Trip trip = Trip.create(tenantId, s.getVehicleId(), null, driverId, driverName, req.purpose().trim(), type,
                blankToNull(req.startLocation()), s.getStartOdometer(), s.getStartAt());
        trip.complete(blankToNull(req.endLocation()), s.getEndOdometer(), s.getEndAt(), null, "Created from tracker data");
        tripRepository.save(trip);
        s.confirm(trip.getId(), userId);
        suggestionRepository.save(s);
        log.info("Trip suggestion confirmed id={} trip={} type={}", id, trip.getId(), type);
        return TripSuggestionDtos.Suggestion.of(s, vehicle.getRegistration(), driverName);
    }

    @Transactional
    public TripSuggestionDtos.Suggestion dismiss(TenantId tenantId, UUID userId, UUID id) {
        TripSuggestion s = suggestionRepository.findByTenantAndId(tenantId, id)
                .orElseThrow(() -> new ResourceNotFoundException("Trip suggestion", id.toString()));
        s.dismiss(userId);
        suggestionRepository.save(s);
        Vehicle v = vehicleRepository.findById(s.getVehicleId()).orElse(null);
        return TripSuggestionDtos.Suggestion.of(s, v == null ? null : v.getRegistration(), null);
    }

    @Transactional(readOnly = true)
    public TripSuggestionDtos.Settings settings(TenantId tenantId) {
        boolean on = settingsRepository.findByTenantId(tenantId).map(TelematicsSettings::isSuggestTrips).orElse(false);
        return new TripSuggestionDtos.Settings(on, suggestionRepository.countPending(tenantId));
    }

    @Transactional
    public TripSuggestionDtos.Settings updateSettings(TenantId tenantId, UUID userId, boolean enabled) {
        TelematicsSettings s = settingsRepository.findByTenantId(tenantId).orElseGet(() -> TelematicsSettings.defaults(tenantId));
        s.applySuggestTrips(enabled, userId);
        settingsRepository.save(s);
        return settings(tenantId);
    }

    private boolean overlapsLoggedTrip(UUID vehicleId, TripDerivationRules.Segment s) {
        return tripRepository.findCovering(vehicleId, s.start()).stream().anyMatch(t -> !"CANCELLED".equals(t.getStatus()))
                || tripRepository.findCovering(vehicleId, s.end()).stream().anyMatch(t -> !"CANCELLED".equals(t.getStatus()));
    }

    private Map<UUID, String> driverNames(List<UUID> ids) {
        if (ids.isEmpty()) return Map.of();
        return driverRepository.findAllById(ids).stream().collect(Collectors.toMap(Driver::getId, Driver::getFullName));
    }

    private static String blankToNull(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
