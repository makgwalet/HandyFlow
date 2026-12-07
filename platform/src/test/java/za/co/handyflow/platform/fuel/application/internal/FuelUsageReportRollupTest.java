package za.co.handyflow.platform.fuel.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.fuel.domain.model.FuelDispatch;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class FuelUsageReportRollupTest {

    private static FuelDispatch dispatch(UUID vehicle, UUID customer, String name, BigDecimal price, BigDecimal cost) {
        FuelDispatch d = FuelDispatch.create(null, UUID.randomUUID(), vehicle, null, customer, name,
                new BigDecimal("100"), price, Instant.now(), null, null, null, null,
                new BigDecimal("1000"), new BigDecimal("900"));
        if (cost != null) d.recordCostSnapshot(cost);
        return d;
    }

    @Test
    void sameVehicleIsOneKeyHoweverTheNameWasTyped() {
        UUID v = UUID.randomUUID();
        assertEquals(FuelUsageReportPdfGenerator.recipientKey(dispatch(v, null, "Truck 1", null, null)),
                FuelUsageReportPdfGenerator.recipientKey(dispatch(v, null, "truck  one", null, null)));
    }

    @Test
    void withoutAnIdTheNameIgnoresCaseAndSpacing() {
        assertEquals(FuelUsageReportPdfGenerator.recipientKey(dispatch(null, null, "Truck 1", null, null)),
                FuelUsageReportPdfGenerator.recipientKey(dispatch(null, null, "  truck   1 ", null, null)));
        assertNotEquals(FuelUsageReportPdfGenerator.recipientKey(dispatch(null, null, "Truck 1", null, null)),
                FuelUsageReportPdfGenerator.recipientKey(dispatch(null, null, "Truck 2", null, null)));
    }

    @Test
    void differentVehiclesWithTheSameNameStaySeparate() {
        assertNotEquals(FuelUsageReportPdfGenerator.recipientKey(dispatch(UUID.randomUUID(), null, "Bakkie", null, null)),
                FuelUsageReportPdfGenerator.recipientKey(dispatch(UUID.randomUUID(), null, "Bakkie", null, null)));
    }

    @Test
    void blankNameAndNoIdIsUnassigned() {
        assertEquals("unassigned", FuelUsageReportPdfGenerator.recipientKey(dispatch(null, null, "  ", null, null)));
    }

    @Test
    void costPrefersTankCostThenSellingPrice() {
        assertEquals(new BigDecimal("20.5"), FuelUsageReportPdfGenerator.unitCost(
                dispatch(null, null, "x", new BigDecimal("25"), new BigDecimal("20.5"))));
        assertEquals(new BigDecimal("25"), FuelUsageReportPdfGenerator.unitCost(
                dispatch(null, null, "x", new BigDecimal("25"), null)));
        assertNull(FuelUsageReportPdfGenerator.unitCost(dispatch(null, null, "x", null, null)));
    }
}
