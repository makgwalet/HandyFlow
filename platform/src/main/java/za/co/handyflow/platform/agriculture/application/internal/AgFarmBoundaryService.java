package za.co.handyflow.platform.agriculture.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.agriculture.domain.model.AgFarm;
import za.co.handyflow.platform.agriculture.domain.model.AgFarmBoundary;
import za.co.handyflow.platform.agriculture.domain.repository.AgFarmBoundaryRepository;
import za.co.handyflow.platform.agriculture.domain.repository.AgFarmRepository;
import za.co.handyflow.platform.agriculture.domain.rules.AgOutlineRules.Point;
import za.co.handyflow.platform.agriculture.dto.AreaOutlineDtos;
import za.co.handyflow.platform.agriculture.dto.AreaOutlineDtos.Boundary;
import za.co.handyflow.platform.agriculture.dto.AreaOutlineDtos.PointDto;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

/** Reads and saves the outline of a whole farm. The farm's typed total hectares is never changed here. */
@Slf4j
@Service
@RequiredArgsConstructor
public class AgFarmBoundaryService {

    private final AgFarmBoundaryRepository boundaries;
    private final AgFarmRepository farms;
    private final AgReferenceChecker references;

    /** The farm's boundary, or null when none is drawn. 404 for a farm that does not exist or is another tenant's. */
    @Transactional(readOnly = true)
    public Boundary get(TenantId tenantId, UUID farmId) {
        AgFarm farm = farms.findActiveById(tenantId, farmId).orElseThrow(() -> new ResourceNotFoundException("Farm", farmId.toString()));
        return boundaries.findByTenantAndFarm(tenantId, farmId).map(b -> toResponse(b, farm)).orElse(null);
    }

    /** Draws the boundary, or replaces the one already there. */
    @Transactional
    public Boundary save(TenantId tenantId, UUID farmId, AreaOutlineDtos.Save req) {
        AgFarm farm = references.requireActiveFarm(tenantId, farmId);
        if (req == null || req.points() == null) throw new IllegalArgumentException("Click at least 3 corners to draw an outline.");
        List<Point> corners = req.points().stream().map(p -> new Point(p.latitude(), p.longitude())).toList();
        AgFarmBoundary boundary = boundaries.findByTenantAndFarm(tenantId, farmId).orElse(null);
        if (boundary == null) boundary = AgFarmBoundary.create(tenantId, farmId, corners);
        else boundary.replace(corners);
        boundaries.save(boundary);
        log.info("Farm boundary saved farm={} corners={} tenant={}", farmId, boundary.getPointCount(), tenantId.getValue());
        return toResponse(boundary, farm);
    }

    @Transactional
    public void remove(TenantId tenantId, UUID farmId) {
        AgFarmBoundary boundary = boundaries.findByTenantAndFarm(tenantId, farmId)
                .orElseThrow(() -> new ResourceNotFoundException("FarmBoundary", farmId.toString()));
        boundaries.delete(boundary);
        log.info("Farm boundary removed farm={} tenant={}", farmId, tenantId.getValue());
    }

    private Boundary toResponse(AgFarmBoundary b, AgFarm farm) {
        return new Boundary(b.getFarmId(), farm.getTotalHectares(), b.getAreaHectares(),
                b.corners().stream().map(p -> new PointDto(p.latitude(), p.longitude())).toList(), b.getUpdatedAt());
    }
}
