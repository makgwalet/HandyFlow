package za.co.handyflow.platform.fleet;

import za.co.handyflow.platform.shared.DomainEvent;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * A workshop job was completed. Published once per work order (use {@code workOrderId} as the posting key). The amounts are what Fleet
 * recorded on the job's cost lines; Fleet does not record VAT, so whether they include it is for the subscriber to decide.
 * {@code accidentId} is set when the job repairs accident damage, so an insurer-paid repair can be told from a normal one.
 */
public record FleetWorkOrderCompletedEvent(
        TenantId tenantId, UUID workOrderId, String reference, UUID vehicleId, String registration, String workType,
        String supplier, String invoiceRef, LocalDate completedOn,
        BigDecimal labour, BigDecimal parts, BigDecimal sublet, BigDecimal other, BigDecimal total,
        UUID accidentId, Instant occurredOn) implements DomainEvent {}
