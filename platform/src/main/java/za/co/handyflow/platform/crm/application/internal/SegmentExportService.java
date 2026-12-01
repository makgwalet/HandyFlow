package za.co.handyflow.platform.crm.application.internal;

import java.io.IOException;
import java.io.Writer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.crm.domain.model.AuditAction;
import za.co.handyflow.platform.crm.domain.model.AuditEntity;
import za.co.handyflow.platform.crm.domain.model.Customer;
import za.co.handyflow.platform.crm.domain.model.Segment;
import za.co.handyflow.platform.crm.domain.repository.CustomerRepository;
import za.co.handyflow.platform.crm.domain.repository.SegmentRepository;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

/** Writes every customer in a segment as CSV (the screen only shows the first 200), and records the export on the audit trail. */
@Service
@RequiredArgsConstructor
public class SegmentExportService {
    private static final int BATCH = 500;

    private final SegmentRepository segments;
    private final SegmentService segmentService;
    private final CustomerRepository customers;
    private final CrmAuditService audit;

    /** The segment's name, for the file name. Not found is a 404. */
    @Transactional(readOnly = true)
    public String nameOf(TenantId tenantId, UUID id) {
        return segments.findByIdAndTenant(tenantId, id).map(Segment::getName)
                .orElseThrow(() -> new ResourceNotFoundException("Segment", id.toString()));
    }

    // Not readOnly: the audit line is a write, and a read-only transaction would drop it.
    @Transactional
    public void exportCsv(TenantId tenantId, UUID id, Writer writer) throws IOException {
        String name = nameOf(tenantId, id);
        List<UUID> ids = segmentService.memberIds(tenantId, id);
        if (ids.size() > SegmentCsvRules.MAX_ROWS) throw new IllegalArgumentException(SegmentCsvRules.tooMany(ids.size()));

        List<Customer> members = new ArrayList<>(ids.size());
        for (int i = 0; i < ids.size(); i += BATCH) members.addAll(customers.findActiveByIds(tenantId, ids.subList(i, Math.min(i + BATCH, ids.size()))));
        members.sort(Comparator.comparing((Customer c) -> c.getName() == null ? "" : c.getName().toLowerCase()).thenComparing(Customer::getId));

        writer.write(CsvRules.BOM);
        writer.write(SegmentCsvRules.header());
        for (Customer c : members) {
            writer.write(SegmentCsvRules.line(new SegmentCsvRules.Row(c.getName(), c.getEmail(), c.getPhone(), c.getCustomerType(), c.getStatus())));
        }
        writer.flush();
        audit.record(tenantId, AuditEntity.SEGMENT, id, name, AuditAction.EXPORTED, "Segment members: " + members.size() + " rows");
    }
}
