package za.co.handyflow.platform.fleet.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import za.co.handyflow.platform.fleet.domain.model.TripSuggestion;

import java.time.Instant;
import java.util.UUID;

/** Trips worked out from tracker data (see TripDerivationRules). */
public final class TripSuggestionDtos {
    private TripSuggestionDtos() {}

    public record Suggestion(UUID id, UUID vehicleId, String registration, UUID driverId, String driverName,
                             Instant startAt, Instant endAt, double startLatitude, double startLongitude,
                             double endLatitude, double endLongitude, int startOdometer, int endOdometer,
                             int distanceKm, String status, UUID tripId) {
        public static Suggestion of(TripSuggestion s, String registration, String driverName) {
            return new Suggestion(s.getId(), s.getVehicleId(), registration, s.getDriverId(), driverName, s.getStartAt(), s.getEndAt(),
                    s.getStartLatitude(), s.getStartLongitude(), s.getEndLatitude(), s.getEndLongitude(),
                    s.getStartOdometer(), s.getEndOdometer(), s.getDistanceKm(), s.getStatus(), s.getTripId());
        }
    }

    public record Confirm(@NotBlank String tripType, @NotBlank @Size(max = 300) String purpose, UUID driverId,
                          @Size(max = 200) String startLocation, @Size(max = 200) String endLocation) {}

    public record Settings(boolean enabled, long pending) {}

    public record SettingsUpdate(boolean enabled) {}
}
