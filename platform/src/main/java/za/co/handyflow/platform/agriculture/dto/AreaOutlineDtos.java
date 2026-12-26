package za.co.handyflow.platform.agriculture.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Request and response shapes for the outline of a production area. */
public final class AreaOutlineDtos {

    private AreaOutlineDtos() {}

    public record PointDto(double latitude, double longitude) {}

    /** The corners in order round the shape. Checked by AgOutlineRules (3 to 200 corners, real places, no crossing sides). */
    public record Save(List<PointDto> points) {}

    /**
     * One drawn area. typedHectares is what a person typed on the area and may be null; mappedHectares is worked out from the corners.
     * Neither changes the other.
     */
    public record Outline(UUID areaId, String name, String areaType, String status, BigDecimal typedHectares,
                          BigDecimal mappedHectares, List<PointDto> points, Instant updatedAt) {}

    /** The outline of a whole farm. typedHectares is the farm's typed total and may be null; neither number changes the other. */
    public record Boundary(UUID farmId, BigDecimal typedHectares, BigDecimal mappedHectares, List<PointDto> points, Instant updatedAt) {}
}
