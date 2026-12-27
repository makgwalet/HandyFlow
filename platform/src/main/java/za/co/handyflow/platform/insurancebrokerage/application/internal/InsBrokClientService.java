package za.co.handyflow.platform.insurancebrokerage.application.internal;

import za.co.handyflow.platform.shared.ListRequest;
import za.co.handyflow.platform.shared.ListQuery;
import za.co.handyflow.platform.shared.ListPages;
import za.co.handyflow.platform.shared.ListPage;
import org.springframework.beans.factory.annotation.Autowired;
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

    @Autowired(required = false)
    private ListPages pages;

    private final InsBrokClientRepository repository;
    private final InsBrokHistoryService history;
    private final InsBrokAccessService access;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;

    @Transactional(readOnly = true)
    public Page<InsBrokClient> list(TenantId tenantId, Pageable pageable) {
        InsBrokAccessService.ClientScope s = access.scope(tenantId);
        return !s.limited() ? repository.findAllActive(tenantId.getValue(), pageable)
                : repository.findAllActiveInScope(tenantId.getValue(), s.useAdviser(), s.adviserParam(), s.useBranch(), s.branchParam(), pageable);
    }

    @Transactional(readOnly = true)
    public List<InsBrokClient> listAll(TenantId tenantId) {
        InsBrokAccessService.ClientScope s = access.scope(tenantId);
        return !s.limited() ? repository.findAllActiveList(tenantId.getValue())
                : repository.findAllActiveListInScope(tenantId.getValue(), s.useAdviser(), s.adviserParam(), s.useBranch(), s.branchParam());
    }

    @Transactional(readOnly = true)
    public InsBrokClient get(TenantId tenantId, UUID id) {
        access.requireClient(tenantId, id);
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
        // The person who adds a client looks after it, so they can still see it when adviser access is switched on.
        client.assignAdviser(InsBrokAccessService.currentUser());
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
        access.requireClient(tenantId, id);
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
        access.requireClient(tenantId, id);
        InsBrokClient client = findActive(tenantId, id);
        client.deactivate();
        InsBrokClient saved = repository.save(client);
        history.record(tenantId, "CLIENT", saved.getId(), "DEACTIVATED", "Client deactivated");
        return saved;
    }

    @Transactional
    public InsBrokClient reactivate(TenantId tenantId, UUID id) {
        access.requireClient(tenantId, id);
        InsBrokClient client = findActive(tenantId, id);
        client.reactivate();
        InsBrokClient saved = repository.save(client);
        history.record(tenantId, "CLIENT", saved.getId(), "REACTIVATED", "Client reactivated");
        return saved;
    }

    /** Sets or removes the adviser. The adviser must be a user of this company. */
    @Transactional
    public InsBrokClient assignAdviser(TenantId tenantId, UUID id, UUID adviserUserId) {
        InsBrokClient client = findActive(tenantId, id);
        if (adviserUserId != null) {
            Integer n = jdbc.queryForObject("SELECT count(*) FROM users WHERE id = ? AND tenant_id = ?", Integer.class,
                    adviserUserId, tenantId.getValue());
            if (n == null || n == 0) throw new IllegalArgumentException("That person is not a user of this company.");
        }
        client.assignAdviser(adviserUserId);
        InsBrokClient saved = repository.save(client);
        history.record(tenantId, "CLIENT", saved.getId(), "ADVISER_CHANGED", adviserUserId == null ? "Adviser removed" : "Adviser changed");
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

    // ── One page at a time ──────────────────────────────────────────────────────

    /** {@link #listAll}, one page at a time. A broker who is limited to an adviser or a branch sees only those clients. */
    @Transactional(readOnly = true)
    public ListPage<InsBrokClient> pageAll(TenantId tenantId, ListRequest ask) {
        InsBrokAccessService.ClientScope s = access.scope(tenantId);
        return pages.page(ListQuery.of("insbrok_clients", tenantId).and("r.deleted_at IS NULL").and("r.adviser_user_id = ?", s.adviserId()).and("r.branch_label_id = ?", s.branchId())
                        .search("r.client_name", "r.registration_or_id_number", "r.contact_email").by("clientName", ListQuery.Key.text("r.client_name")).newest("createdAt", ListQuery.Key.instant("r.created_at")),
                ask, InsBrokClient.class, InsBrokClient::getId, found -> found);
    }
}
