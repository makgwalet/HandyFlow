package za.co.handyflow.platform.agriculture.domain.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.agriculture.domain.rules.AgOutlineRules.Point;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class AgFarmBoundaryTest {

    private static final TenantId T = TenantId.of(UUID.randomUUID());
    private static final UUID FARM = UUID.randomUUID();

    private static List<Point> square(double size) {
        return List.of(new Point(-26.0, 28.0), new Point(-26.0 + size, 28.0), new Point(-26.0 + size, 28.0 + size), new Point(-26.0, 28.0 + size));
    }

    @Test
    @DisplayName("a new boundary stores the cleaned corners, their count and the worked-out area")
    void created() {
        AgFarmBoundary o = AgFarmBoundary.create(T, FARM, square(0.001));
        assertEquals(4, o.getPointCount());
        assertEquals(4, o.corners().size());
        assertTrue(o.getAreaHectares().compareTo(BigDecimal.ZERO) > 0);
        assertEquals(FARM, o.getFarmId());
    }

    @Test
    @DisplayName("drawing again replaces the corners and the area; a bad outline changes nothing")
    void replaced() {
        AgFarmBoundary o = AgFarmBoundary.create(T, FARM, square(0.001));
        BigDecimal before = o.getAreaHectares();
        o.replace(square(0.002));
        assertTrue(o.getAreaHectares().compareTo(before) > 0);
        String kept = o.getPoints();
        assertThrows(IllegalArgumentException.class, () -> o.replace(List.of(new Point(0, 0), new Point(1, 1), new Point(1, 0), new Point(0, 1))));
        assertEquals(kept, o.getPoints());
    }

    @Test
    @DisplayName("tenant and farm are required, and a bad outline cannot be created")
    void required() {
        assertThrows(IllegalArgumentException.class, () -> AgFarmBoundary.create(null, FARM, square(0.001)));
        assertThrows(IllegalArgumentException.class, () -> AgFarmBoundary.create(T, null, square(0.001)));
        assertThrows(IllegalArgumentException.class, () -> AgFarmBoundary.create(T, FARM, List.of(new Point(0, 0))));
    }
}
