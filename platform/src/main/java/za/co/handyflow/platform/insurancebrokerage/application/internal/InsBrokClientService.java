package za.co.handyflow.platform.insurancebrokerage.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.insurancebrokerage.domain.model.InsBrokClient;
import za.co.handyflow.platform.insurancebrokerage.domain.repository.InsBrokClientRepository;
import za.co.handyflow.platform.insurancebrokerage.domain.rules.InsBrokRules;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class InsBrokClientService {

    private final InsBrokClientRepository repository;
    private final InsBrokHistoryService history;

    @Transactional(readOnly = true)
    public Page<InsBrokClient> list(TenantId tenantId, Pageable pageable) {
        return repository.findAllActive(tenantId.getValue(), pageable);
    }

    @Transactional(readOnly = true)
    public List<InsBrokClient> listAll(TenantId tenantId) {
        return repository.findAllActiveList(tenantId.getValue());
    }

    @Transactional(readOnly = true)
    public InsBrokClient get(TenantId tenantId, UUID id) {
        return findActive(tenantId, id);
    }

    @Transactional
    public InsBrokClient create(TenantId tenantId, String clientName, String clientType,
                                 String registrationOrIdNumber, String contactName, String contactEmail,
                                 String contactPhone, String address, BigDecimal defaultCommissionRatePct,
                                 String notes) {
        InsBrokRules.requireClient(clientType, defaultCommissionRatePct);
        InsBrokClient client = InsBrokClient.create(tenantId.getValue(), clientName, clientType,
                registrationOrIdNumber, contactName, contactEmail, contactPhone, address,
                defaultCommissionRatePct, notes);
        InsBrokClient saved = repository.save(client);
        history.record(tenantId, "CLIENT", saved.getId(), "CREATED", "Client created");
        return saved;
    }

    @Transactional
    public InsBrokClient update(TenantId tenantId, UUID id, String clientName, String clientType,
                                 String registrationOrIdNumber, String contactName, String contactEmail,
                                 String contactPhone, String address, BigDecimal defaultCommissionRatePct,
                                 String notes) {
        InsBrokRules.requireClient(clientType, defaultCommissionRatePct);
        InsBrokClient client = findActive(tenantId, id);
        java.util.Map<String, Object> before = snapshot(client);
        client.update(clientName, clientType, registrationOrIdNumber, contactName, contactEmail, contactPhone,
                address, defaultCommissionRatePct, notes);
        InsBrokClient saved = repository.save(client);
        // Field names only: client details are personal, so the record never holds the values themselves.
        history.record(tenantId, "CLIENT", saved.getId(), "UPDATED", InsBrokRules.changeSummary(before, snapshot(saved), false));
        return saved;
    }

    @Transactional
    public InsBrokClient deactivate(TenantId tenantId, UUID id) {
        InsBrokClient client = findActive(tenantId, id);
        client.deactivate();
        InsBrokClient saved = repository.save(client);
        history.record(tenantId, "CLIENT", saved.getId(), "DEACTIVATED", "Client deactivated");
        return saved;
    }

    @Transactional
    public InsBrokClient reactivate(TenantId tenantId, UUID id) {
        InsBrokClient client = findActive(tenantId, id);
        client.reactivate();
        InsBrokClient saved = repository.save(client);
        history.record(tenantId, "CLIENT", saved.getId(), "REACTIVATED", "Client reactivated");
        return saved;
    }

    private static java.util.Map<String, Object> snapshot(InsBrokClient c) {
        java.util.Map<String, Object> m = new java.util.LinkedHashMap<>();
        m.put("name", c.getClientName());
        m.put("type", c.getClientType());
        m.put("id or registration number", c.getRegistrationOrIdNumber());
        m.put("contact name", c.getContactName());
        m.put("contact email", c.getContactEmail());
        m.put("contact phone", c.getContactPhone());
        m.put("address", c.getAddress());
        m.put("default commission rate", c.getDefaultCommissionRatePct());
        m.put("notes", c.getNotes());
        return m;
    }

    /** Package-private: read by InsBrokCommissionInvoiceService to resolve the default commission rate. */
    InsBrokClient findActive(TenantId tenantId, UUID id) {
        return repository.findActiveById(tenantId.getValue(), id)
                .orElseThrow(() -> new ResourceNotFoundException("InsBrokClient", id.toString()));
    }
}
