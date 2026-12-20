package za.co.handyflow.platform.fleet;

import za.co.handyflow.platform.shared.DomainEvent;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Fuel bought away from the company's own tank and typed into Fleet's fuel log. Fuel drawn from the company's own tank is not
 * published here: the Fuel module owns that and costs it itself, so posting it again would count it twice.
 * {@code totalCost} may be null when the person gave no cost; there is then nothing to post.
 */
public record FleetFuelPurchasedEvent(
        TenantId tenantId, UUID fillupId, UUID vehicleId, String registration, LocalDate filledOn, BigDecimal litres,
        BigDecimal totalCost, String station, String receiptRef, Instant occurredOn) implements DomainEvent {}
