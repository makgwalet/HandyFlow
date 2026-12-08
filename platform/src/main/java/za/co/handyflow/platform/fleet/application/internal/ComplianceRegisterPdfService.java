package za.co.handyflow.platform.fleet.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.fleet.domain.model.Vehicle;
import za.co.handyflow.platform.fleet.domain.repository.VehicleRepository;
import za.co.handyflow.platform.fleet.dto.VehicleComplianceResponse;
import za.co.handyflow.platform.identity.TenantDetails;
import za.co.handyflow.platform.identity.TenantFacade;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.document.DocumentBranding;
import za.co.handyflow.platform.shared.document.DocumentRenderer;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;

/** The fleet compliance register PDF, in landscape. Layout: {@code documents/fleet-compliance-register.html}. */
@Service
@RequiredArgsConstructor
public class ComplianceRegisterPdfService {

    private static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");

    private final VehicleRepository vehicleRepository;
    private final FleetComplianceService complianceService;
    private final TenantFacade tenantFacade;
    private final DocumentRenderer renderer;

    @Transactional(readOnly = true)
    public byte[] generate(TenantId tenantId) {
        Page<Vehicle> page = vehicleRepository.findAllActive(tenantId, PageRequest.of(0, ComplianceRegisterModel.MAX_VEHICLES));
        List<ComplianceRegisterModel.VehicleIn> vehicles = page.getContent().stream().map(v -> {
            VehicleComplianceResponse c = complianceService.getCompliance(tenantId, v.getId());
            return new ComplianceRegisterModel.VehicleIn(v.getRegistration(), v.getMake() + " " + v.getModel(),
                    c.overallStatus().name(),
                    c.items().stream().map(i -> new ComplianceRegisterModel.Item(i.key(), i.status().name(),
                            i.expiryDate(), i.daysRemaining(), i.detail())).toList());
        }).toList();

        TenantDetails tenant = tenantFacade.findTenantDetails(tenantId).orElse(null);
        DocumentBranding brand = DocumentBranding.of(tenant == null ? null : tenant.companyName(),
                tenantFacade.findBrandColor(tenantId).orElse(null), tenant == null ? null : tenant.logoUrl(), null, true);
        ComplianceRegisterModel doc = ComplianceRegisterModel.of(brand.companyName(), vehicles,
                page.getTotalElements() > vehicles.size(), ZonedDateTime.now(SAST));
        return renderer.pdf("fleet-compliance-register", Map.of("doc", doc, "brand", brand));
    }
}
