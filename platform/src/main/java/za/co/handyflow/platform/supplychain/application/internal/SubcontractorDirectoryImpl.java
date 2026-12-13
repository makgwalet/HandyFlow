package za.co.handyflow.platform.supplychain.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.projects.SubcontractorDirectory;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.supplychain.domain.enums.SupplierStatus;
import za.co.handyflow.platform.supplychain.domain.model.ScSupplier;
import za.co.handyflow.platform.supplychain.domain.repository.ScSupplierRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Gives Projects its view of suppliers (see {@link SubcontractorDirectory}); the dependency runs Supply chain -> Projects. */
@Component
@RequiredArgsConstructor
public class SubcontractorDirectoryImpl implements SubcontractorDirectory {

    private final ScSupplierRepository suppliers;
    private final SupplierComplianceService compliance;

    @Override
    @Transactional(readOnly = true)
    public Optional<Supplier> find(TenantId tenantId, UUID supplierId) {
        return suppliers.findByTenantIdAndId(tenantId.getValue(), supplierId).filter(s -> s.getDeletedAt() == null).map(SubcontractorDirectoryImpl::view);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Supplier> activeSuppliers(TenantId tenantId, String query) {
        var page = PageRequest.of(0, 50);
        var found = query == null || query.isBlank()
                ? suppliers.findByTenantIdAndStatus(tenantId.getValue(), SupplierStatus.ACTIVE, page)
                : suppliers.search(tenantId.getValue(), query.trim(), page);
        return found.getContent().stream().map(SubcontractorDirectoryImpl::view).filter(Supplier::active).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Compliance compliance(TenantId tenantId, UUID supplierId) {
        var r = compliance.evaluate(tenantId, supplierId);
        return new Compliance(r.overall().name(),
                r.problems().stream().map(i -> i.type() + " " + i.status().name().toLowerCase()).toList());
    }

    private static Supplier view(ScSupplier s) {
        return new Supplier(s.getId(), s.getName(), s.getStatus() == SupplierStatus.ACTIVE);
    }
}
