package za.co.handyflow.platform.fleet;

import za.co.handyflow.platform.shared.DomainEvent;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * A vehicle was declared a write-off, or its write-off details (salvage, insurance settlement) were later changed.
 * {@code revision} is 0 on the declaration and the time of the change in epoch milliseconds on each later change, so a subscriber can post the first and reconcile the rest in order
 * (key on {@code writeOffId} and {@code revision}). Settlement and salvage are usually unknown on day one.
 */
public record FleetVehicleWrittenOffEvent(
        TenantId tenantId, UUID writeOffId, UUID vehicleId, String registration, LocalDate decisionDate,
        BigDecimal preAccidentValue, BigDecimal salvageValue, BigDecimal insuranceSettlement, UUID accidentId,
        long revision, Instant occurredOn) implements DomainEvent {}
