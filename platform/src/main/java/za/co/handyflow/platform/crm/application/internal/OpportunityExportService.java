package za.co.handyflow.platform.crm.application.internal;

import java.io.IOException;
import java.io.Writer;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.crm.domain.model.AuditAction;
import za.co.handyflow.platform.crm.domain.model.AuditEntity;
import za.co.handyflow.platform.crm.domain.model.Customer;
import za.co.handyflow.platform.crm.domain.model.Opportunity;
import za.co.handyflow.platform.crm.domain.repository.CustomerRepository;
import za.co.handyflow.platform.crm.domain.repository.OpportunityRepository;
import za.co.handyflow.platform.notifications.application.UserRecipientResolver;
import za.co.handyflow.platform.shared.TenantId;

/** Writes the opportunities as CSV, and records on the audit trail that someone took them out. */
@Service
@RequiredArgsConstructor
public class OpportunityExportService {
    private final OpportunityRepository opportunities;
    private final CustomerRepository customers;
    private final UserRecipientResolver users;
    private final CrmAuditService audit;

    // Not readOnly: the audit line is a write, and a read-only transaction would drop it.
    @Transactional
    public void exportCsv(TenantId tenantId, boolean openOnly, Writer writer) throws IOException {
        List<Opportunity> all = opportunities.findEveryActive(tenantId).stream()
                .filter(o -> !openOnly || o.getStage().isOpen())
                .sorted(Comparator.comparing((Opportunity o) -> o.getExpectedCloseDate(), Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(Opportunity::getCreatedAt).thenComparing(Opportunity::getId))
                .toList();
        if (all.size() > OpportunityCsvRules.MAX_ROWS) throw new IllegalArgumentException(OpportunityCsvRules.tooMany(all.size()));

        Map<UUID, String> companies = new HashMap<>();
        List<UUID> ids = all.stream().map(Opportunity::getCustomerId).distinct().toList();
        if (!ids.isEmpty()) for (Customer c : customers.findActiveByIds(tenantId, ids)) companies.put(c.getId(), c.getName());
        Map<UUID, String> owners = new HashMap<>();

        writer.write(CsvRules.BOM);
        writer.write(OpportunityCsvRules.header());
        for (Opportunity o : all) {
            String owner = o.getOwnerId() == null ? "" : owners.computeIfAbsent(o.getOwnerId(),
                    id -> users.resolveUser(tenantId, id).map(r -> r.displayName() == null ? "" : r.displayName()).orElse(""));
            writer.write(OpportunityCsvRules.line(new OpportunityCsvRules.Row(o.getName(), companies.getOrDefault(o.getCustomerId(), ""), o.getStage(),
                    o.getAmount(), OpportunityRules.weighted(o.getStage(), o.getAmount()), o.getExpectedCloseDate(), owner,
                    o.getLostReason(), o.getLostNote(), o.getCreatedAt(), o.getClosedAt())));
        }
        writer.flush();
        audit.record(tenantId, AuditEntity.OPPORTUNITY, null, "Opportunity export", AuditAction.EXPORTED,
                (openOnly ? "Open opportunities: " : "All opportunities: ") + all.size() + " rows");
    }
}
