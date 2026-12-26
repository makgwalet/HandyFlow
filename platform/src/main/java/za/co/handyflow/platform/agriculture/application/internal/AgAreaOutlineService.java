package za.co.handyflow.platform.agriculture.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.agriculture.domain.model.AgAreaOutline;
import za.co.handyflow.platform.agriculture.domain.model.AgProductionArea;
import za.co.handyflow.platform.agriculture.domain.repository.AgAreaOutlineRepository;
import za.co.handyflow.platform.agriculture.domain.repository.AgProductionAreaRepository;
import za.co.handyflow.platform.agriculture.domain.rules.AgOutlineRules.Point;
import za.co.handyflow.platform.agriculture.dto.AreaOutlineDtos;
import za.co.handyflow.platform.agriculture.dto.AreaOutlineDtos.Outline;
import za.co.handyflow.platform.agriculture.dto.AreaOutlineDtos.PointDto;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Reads and saves the outline of a production area. The typed size of the area is never changed here. */
@Slf4j
@Service
@RequiredArgsConstructor
public class AgAreaOutlineService {

    private final AgAreaOutlineRepository outlines;
    private final AgProductionAreaRepository areas;

    @Transactional(readOnly = true)
    public List<Outline> forFarm(TenantId tenantId, UUID farmId) {
        Map<UUID, AgProductionArea> byId = new HashMap<>();
        for (AgProductionArea a : outlines.areasWithOutline(tenantId, farmId)) byId.put(a.getId(), a);
        return outlines.findForFarm(tenantId, farmId).stream()
                .filter(o -> byId.containsKey(o.getAreaId()))
                .map(o -> toResponse(o, byId.get(o.getAreaId())))
                .toList();
    }

    /** Draws the outline, or replaces the one already there. 404 for an area that does not exist, is deleted or is another tenant's. */
    @Transactional
    public Outline save(TenantId tenantId, UUID areaId, AreaOutlineDtos.Save req) {
        AgProductionArea area = areas.findActiveById(tenantId, areaId)
                .orElseThrow(() -> new ResourceNotFoundException("ProductionArea", areaId.toString()));
        if (req == null || req.points() == null) throw new IllegalArgumentException("Click at least 3 corners to draw an outline.");
        List<Point> corners = req.points().stream().map(p -> new Point(p.latitude(), p.longitude())).toList();
        AgAreaOutline outline = outlines.findByTenantAndArea(tenantId, areaId).orElse(null);
        if (outline == null) outline = AgAreaOutline.create(tenantId, area.getFarmId(), areaId, corners);
        else outline.replace(corners);
        outlines.save(outline);
        log.info("Area outline saved area={} corners={} tenant={}", areaId, outline.getPointCount(), tenantId.getValue());
        return toResponse(outline, area);
    }

    @Transactional
    public void remove(TenantId tenantId, UUID areaId) {
        AgAreaOutline outline = outlines.findByTenantAndArea(tenantId, areaId)
                .orElseThrow(() -> new ResourceNotFoundException("AreaOutline", areaId.toString()));
        outlines.delete(outline);
        log.info("Area outline removed area={} tenant={}", areaId, tenantId.getValue());
    }

    private Outline toResponse(AgAreaOutline o, AgProductionArea a) {
        return new Outline(a.getId(), a.getName(), a.getAreaType(), a.getStatus(), a.getSizeHectares(), o.getAreaHectares(),
                o.corners().stream().map(p -> new PointDto(p.latitude(), p.longitude())).toList(), o.getUpdatedAt());
    }
}
