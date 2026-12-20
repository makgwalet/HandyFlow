package za.co.handyflow.platform.fleet.application.internal;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.fleet.FleetFuelPurchasedEvent;
import za.co.handyflow.platform.fleet.FleetVehicleDisposedEvent;
import za.co.handyflow.platform.fleet.FleetVehicleWrittenOffEvent;
import za.co.handyflow.platform.fleet.FleetWorkOrderCompletedEvent;
import za.co.handyflow.platform.fleet.domain.model.FuelFillup;
import za.co.handyflow.platform.fleet.domain.model.Vehicle;
import za.co.handyflow.platform.fleet.domain.model.VehicleDisposal;
import za.co.handyflow.platform.fleet.domain.model.VehicleWriteOff;
import za.co.handyflow.platform.fleet.domain.model.WorkOrder;
import za.co.handyflow.platform.fleet.domain.model.WorkOrderLineType;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.time.LocalDate;

/**
 * Tells the rest of the platform what Fleet did with money (audit E10), so Accounting or AP can post it once something subscribes.
 * Fleet posts nothing itself: choosing the ledger accounts is the accountant's decision. The publisher is optional so a service
 * built without Spring (a unit test) still works, and a failure to publish never undoes the business action.
 * Events are published inside the caller's transaction, so Spring Modulith keeps them until delivered.
 */
@Slf4j
@Component
public class FleetAccountingEvents {

    @Autowired(required = false)
    private ApplicationEventPublisher publisher;

    public void workOrderCompleted(WorkOrder wo, Vehicle vehicle, String supplier, LocalDate completedOn) {
        publish(new FleetWorkOrderCompletedEvent(wo.getTenantId(), wo.getId(), wo.getReferenceNumber(), vehicle.getId(),
                vehicle.getRegistration(), wo.getType().name(), supplier, wo.getInvoiceRef(), completedOn,
                wo.getTotalFor(WorkOrderLineType.LABOUR), wo.getTotalFor(WorkOrderLineType.PART),
                wo.getTotalFor(WorkOrderLineType.SUBLET), wo.getTotalFor(WorkOrderLineType.OTHER), wo.getActualTotal(),
                wo.getAccidentId(), Instant.now()));
    }

    /** Only for fuel typed in by hand, never fuel drawn from the company tank (the Fuel module costs that). */
    public void fuelPurchased(FuelFillup f, Vehicle vehicle) {
        if (f.getTotalCost() == null || f.getTotalCost().signum() <= 0 || f.getSourceFuelDispatchId() != null) return;
        publish(new FleetFuelPurchasedEvent(TenantId.of(f.getTenantId()), f.getId(), vehicle.getId(), vehicle.getRegistration(),
                f.getFilledAt(), f.getLitres(), f.getTotalCost(), f.getStation(), f.getReceiptRef(), Instant.now()));
    }

    public void disposed(VehicleDisposal d, Vehicle vehicle, String target) {
        publish(new FleetVehicleDisposedEvent(d.getTenantId(), d.getId(), vehicle.getId(), vehicle.getRegistration(), target,
                d.getDisposalMethod() == null ? null : d.getDisposalMethod().name(), d.getCounterpartyName(), d.getDisposalDate(),
                d.getSalePrice(), d.getBookValueAtDisposal(), d.getFinanceSettlementAmount(), d.getAccountingReference(), Instant.now()));
    }

    public void writtenOff(VehicleWriteOff w, Vehicle vehicle, long revision) {
        publish(new FleetVehicleWrittenOffEvent(w.getTenantId(), w.getId(), vehicle.getId(), vehicle.getRegistration(),
                w.getDecisionDate(), w.getPreAccidentValue(), w.getSalvageValue(), w.getInsuranceSettlementAmount(),
                w.getAccidentId(), revision, Instant.now()));
    }

    private void publish(Object event) {
        if (publisher == null) return;
        try {
            publisher.publishEvent(event);
        } catch (RuntimeException e) {
            log.error("Could not publish {}: {}", event.getClass().getSimpleName(), e.getMessage(), e);
        }
    }
}
