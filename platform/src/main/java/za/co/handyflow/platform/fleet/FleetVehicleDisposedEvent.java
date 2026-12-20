package za.co.handyflow.platform.fleet;

import za.co.handyflow.platform.shared.DomainEvent;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * A vehicle was sold, transferred or disposed of. Published once per disposal (key on {@code disposalId}). {@code bookValue} is the
 * value typed on the vehicle, not a depreciated figure: Fleet keeps no depreciation schedule, so the accountant owns that.
 */
public record FleetVehicleDisposedEvent(
        TenantId tenantId, UUID disposalId, UUID vehicleId, String registration, String target, String method,
        String counterparty, LocalDate disposalDate, BigDecimal salePrice, BigDecimal bookValue,
        BigDecimal financeSettlement, String accountingReference, Instant occurredOn) implements DomainEvent {}
