package za.co.handyflow.platform.insurancebrokerage.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.insurancebrokerage.domain.model.InsBrokInsurer;
import za.co.handyflow.platform.insurancebrokerage.domain.repository.InsBrokInsurerRepository;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class InsBrokInsurerService {

    private final InsBrokInsurerRepository repository;
    private final InsBrokHistoryService history;

    @Transactional(readOnly = true)
    public Page<InsBrokInsurer> list(TenantId tenantId, Pageable pageable) {
        return repository.findAllActive(tenantId.getValue(), pageable);
    }

    @Transactional(readOnly = true)
    public List<InsBrokInsurer> listAll(TenantId tenantId) {
        return repository.findAllActiveList(tenantId.getValue());
    }

    @Transactional(readOnly = true)
    public InsBrokInsurer get(TenantId tenantId, UUID id) {
        return findActive(tenantId, id);
    }

    @Transactional
    public InsBrokInsurer create(TenantId tenantId, String name, String contactName, String contactEmail,
                                  String contactPhone, String notes) {
        InsBrokInsurer insurer = InsBrokInsurer.create(tenantId.getValue(), name, contactName, contactEmail,
                contactPhone, notes);
        InsBrokInsurer saved = repository.save(insurer);
        history.record(tenantId, "INSURER", saved.getId(), "CREATED", "Insurer created");
        return saved;
    }

    @Transactional
    public InsBrokInsurer update(TenantId tenantId, UUID id, String name, String contactName, String contactEmail,
                                  String contactPhone, String notes) {
        InsBrokInsurer insurer = findActive(tenantId, id);
        java.util.Map<String, Object> before = snapshot(insurer);
        insurer.update(name, contactName, contactEmail, contactPhone, notes);
        InsBrokInsurer saved = repository.save(insurer);
        history.record(tenantId, "INSURER", saved.getId(), "UPDATED",
                za.co.handyflow.platform.insurancebrokerage.domain.rules.InsBrokRules.changeSummary(before, snapshot(saved), false));
        return saved;
    }

    @Transactional
    public InsBrokInsurer deactivate(TenantId tenantId, UUID id) {
        InsBrokInsurer insurer = findActive(tenantId, id);
        insurer.deactivate();
        InsBrokInsurer saved = repository.save(insurer);
        history.record(tenantId, "INSURER", saved.getId(), "DEACTIVATED", "Insurer deactivated");
        return saved;
    }

    @Transactional
    public InsBrokInsurer reactivate(TenantId tenantId, UUID id) {
        InsBrokInsurer insurer = findActive(tenantId, id);
        insurer.reactivate();
        InsBrokInsurer saved = repository.save(insurer);
        history.record(tenantId, "INSURER", saved.getId(), "REACTIVATED", "Insurer reactivated");
        return saved;
    }

    private static java.util.Map<String, Object> snapshot(InsBrokInsurer i) {
        java.util.Map<String, Object> m = new java.util.LinkedHashMap<>();
        m.put("name", i.getName());
        m.put("contact name", i.getContactName());
        m.put("contact email", i.getContactEmail());
        m.put("contact phone", i.getContactPhone());
        m.put("notes", i.getNotes());
        return m;
    }

    /** Package-private: read by InsBrokPolicyService to check a quote's insurer belongs to this company. */
    InsBrokInsurer findActive(TenantId tenantId, UUID id) {
        return repository.findActiveById(tenantId.getValue(), id)
                .orElseThrow(() -> new ResourceNotFoundException("InsBrokInsurer", id.toString()));
    }
}
