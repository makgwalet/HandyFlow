package za.co.handyflow.platform.fleet.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/** Rows read from a spreadsheet by the screen. {@code dryRun} checks every row and creates nothing. Every value is text on purpose. */
public final class FleetImportDtos {
    private FleetImportDtos() {}

    public record VehicleRows(@NotNull @Size(min = 1, max = 500) List<Vehicle> rows, boolean dryRun) {
        public record Vehicle(String registration, String make, String model, String year, String vehicleType, String fuelType,
                              String colour, String vin, String engineNumber, String odometer, String licenceDiscExpiry,
                              String roadworthyExpiry, String insuranceExpiry, String serviceIntervalKm,
                              String tankCapacityLitres, String gvmKg, String notes) {}
    }

    public record DriverRows(@NotNull @Size(min = 1, max = 500) List<Driver> rows, boolean dryRun) {
        public record Driver(String firstName, String lastName, String phone, String email, String idNumber, String licenseNumber,
                             String licenseCode, String licenseExpiry, String prdpRequired, String prdpNumber, String prdpCategory,
                             String prdpExpiry, String department) {}
    }

    public record Result(boolean dryRun, int total, int ready, int duplicates, int errors, List<Row> rows) {
        /** {@code status} is OK, DUPLICATE or ERROR. For a real import, OK means created. */
        public record Row(int line, String key, String status, String message) {}
    }
}
