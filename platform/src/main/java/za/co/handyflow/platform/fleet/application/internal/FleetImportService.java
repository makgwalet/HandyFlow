package za.co.handyflow.platform.fleet.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.fleet.application.internal.FleetImportRules.DriverResult;
import za.co.handyflow.platform.fleet.application.internal.FleetImportRules.VehicleResult;
import za.co.handyflow.platform.fleet.domain.model.Driver;
import za.co.handyflow.platform.fleet.domain.model.Vehicle;
import za.co.handyflow.platform.fleet.domain.repository.DriverRepository;
import za.co.handyflow.platform.fleet.domain.repository.VehicleRepository;
import za.co.handyflow.platform.fleet.dto.FleetImportDtos;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

/**
 * Creates vehicles and drivers from rows the screen has read. Every row is checked by {@link FleetImportRules}; a duplicate is
 * skipped and never overwritten; a dry run creates nothing. Rows that pass are created in one transaction, so a failure part-way
 * leaves no half-imported file. When the plan has room for only some of the vehicles (and plan enforcement is on), the first
 * ones that fit are created and the rest are reported with the reason.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FleetImportService {

    private static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");

    private final VehicleRepository vehicleRepository;
    private final DriverRepository driverRepository;

    @Autowired(required = false)
    private FleetEntitlements entitlements;

    @Transactional
    public FleetImportDtos.Result importVehicles(TenantId tenantId, FleetImportDtos.VehicleRows req) {
        List<FleetImportRules.VehicleRow> rows = req.rows() == null ? List.of() : req.rows().stream()
                .map(r -> new FleetImportRules.VehicleRow(r.registration(), r.make(), r.model(), r.year(), r.vehicleType(), r.fuelType(),
                        r.colour(), r.vin(), r.engineNumber(), r.odometer(), r.licenceDiscExpiry(), r.roadworthyExpiry(),
                        r.insuranceExpiry(), r.serviceIntervalKm(), r.tankCapacityLitres(), r.gvmKg(), r.notes())).toList();
        FleetImportRules.requireRowCount(rows.size());

        List<VehicleResult> planned = FleetImportRules.planVehicles(rows, new FleetImportRules.VehicleContext(
                new HashSet<>(vehicleRepository.findAllRegistrations(tenantId).stream().map(FleetImportRules::registration).toList()),
                new HashSet<>(vehicleRepository.findAllVins(tenantId).stream().map(FleetImportRules::identifier).toList()),
                new HashSet<>(vehicleRepository.findAllEngineNumbers(tenantId).stream().map(FleetImportRules::identifier).toList()),
                LocalDate.now(SAST)));

        // Plan limit: the first rows that fit are kept, the rest are told why. Only ever applies when enforcement is on.
        int room = entitlements == null ? Integer.MAX_VALUE : entitlements.vehicleRoom(tenantId);
        List<VehicleResult> results = new ArrayList<>();
        int kept = 0;
        for (VehicleResult r : planned) {
            if (FleetImportRules.OK.equals(r.status()) && kept >= room) {
                results.add(new VehicleResult(r.line(), r.key(), FleetImportRules.ERROR,
                        "Your plan has no room for this vehicle. Retire a vehicle you no longer run, or upgrade the plan, then import it again.", null));
            } else {
                if (FleetImportRules.OK.equals(r.status())) kept++;
                results.add(r);
            }
        }

        if (!req.dryRun()) {
            List<Vehicle> created = new ArrayList<>();
            for (VehicleResult r : results) {
                if (!FleetImportRules.OK.equals(r.status())) continue;
                FleetImportRules.VehicleParsed p = r.parsed();
                Vehicle v = Vehicle.create(tenantId, p.registration(), p.make(), p.model(), p.year(), p.colour(), p.vin(), p.vehicleType(),
                        p.fuelType(), p.licenceDiscExpiry(), p.roadworthyExpiry(), p.insuranceExpiry(), null, p.tankCapacityLitres(),
                        p.serviceIntervalKm(), null, null, p.notes());
                v.updateIdentity(p.vin(), p.engineNumber(), null, null, null, null, null, p.gvmKg(), null, null, null,
                        null, null, null, null, null, null);
                if (p.odometer() > 0) v.updateOdometer(p.odometer());
                created.add(v);
            }
            vehicleRepository.saveAll(created);
            log.info("Vehicle import created={} total={} tenant={}", created.size(), results.size(), tenantId.getValue());
        }

        return new FleetImportDtos.Result(req.dryRun(), results.size(),
                (int) FleetImportRules.count(results, FleetImportRules.OK), (int) FleetImportRules.count(results, FleetImportRules.DUPLICATE),
                (int) FleetImportRules.count(results, FleetImportRules.ERROR),
                results.stream().map(r -> new FleetImportDtos.Result.Row(r.line(), r.key(), r.status(), r.message())).toList());
    }

    @Transactional
    public FleetImportDtos.Result importDrivers(TenantId tenantId, FleetImportDtos.DriverRows req) {
        List<FleetImportRules.DriverRow> rows = req.rows() == null ? List.of() : req.rows().stream()
                .map(r -> new FleetImportRules.DriverRow(r.firstName(), r.lastName(), r.phone(), r.email(), r.idNumber(), r.licenseNumber(),
                        r.licenseCode(), r.licenseExpiry(), r.prdpRequired(), r.prdpNumber(), r.prdpCategory(), r.prdpExpiry(), r.department())).toList();
        FleetImportRules.requireRowCount(rows.size());

        List<DriverResult> results = FleetImportRules.planDrivers(rows, new FleetImportRules.DriverContext(
                new HashSet<>(driverRepository.findAllIdNumbers(tenantId).stream().map(FleetImportRules::identifier).toList()),
                new HashSet<>(driverRepository.findAllLicenseNumbers(tenantId).stream().map(FleetImportRules::identifier).toList()),
                LocalDate.now(SAST)));

        if (!req.dryRun()) {
            List<Driver> created = new ArrayList<>();
            for (DriverResult r : results) {
                if (!FleetImportRules.OK.equals(r.status())) continue;
                FleetImportRules.DriverParsed p = r.parsed();
                Driver d = Driver.create(tenantId, p.firstName(), p.lastName(), p.phone(), p.email(), p.idNumber(), p.licenseNumber(),
                        p.licenseCode(), p.licenseExpiry(), p.prdpRequired(), p.prdpNumber(), p.prdpCategory(), p.prdpExpiry(), null);
                d.setDepartment(p.department());
                created.add(d);
            }
            driverRepository.saveAll(created);
            log.info("Driver import created={} total={} tenant={}", created.size(), results.size(), tenantId.getValue());
        }

        return new FleetImportDtos.Result(req.dryRun(), results.size(),
                (int) FleetImportRules.count(results, FleetImportRules.OK), (int) FleetImportRules.count(results, FleetImportRules.DUPLICATE),
                (int) FleetImportRules.count(results, FleetImportRules.ERROR),
                results.stream().map(r -> new FleetImportDtos.Result.Row(r.line(), r.key(), r.status(), r.message())).toList());
    }
}
