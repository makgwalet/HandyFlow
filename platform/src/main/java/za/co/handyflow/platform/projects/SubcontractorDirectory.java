package za.co.handyflow.platform.projects;

import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * What Projects needs to know about suppliers it sublets work to. Projects owns this interface and Supply chain implements it,
 * so the dependency runs Supply chain -> Projects only (the other way round would be a cycle).
 */
public interface SubcontractorDirectory {

    record Supplier(UUID id, String name, boolean active) {}

    /** {@code overall} is NOT_REQUIRED, COMPLIANT, EXPIRING or NON_COMPLIANT; {@code problems} are readable ("TAX_CLEARANCE missing"). */
    record Compliance(String overall, List<String> problems) {
        public boolean blocked() { return "NON_COMPLIANT".equals(overall); }
    }

    Optional<Supplier> find(TenantId tenantId, UUID supplierId);

    /** Active suppliers whose name or email contains the text (all of them, first 50, when blank). */
    List<Supplier> activeSuppliers(TenantId tenantId, String query);

    Compliance compliance(TenantId tenantId, UUID supplierId);
}
