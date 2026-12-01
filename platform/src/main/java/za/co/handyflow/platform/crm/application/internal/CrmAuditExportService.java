package za.co.handyflow.platform.crm.application.internal;

import java.io.IOException;
import java.io.Writer;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.crm.domain.model.AuditEntity;
import za.co.handyflow.platform.crm.domain.model.CrmAuditEvent;
import za.co.handyflow.platform.crm.domain.repository.CrmAuditEventRepository;
import za.co.handyflow.platform.notifications.application.UserRecipientResolver;
import za.co.handyflow.platform.shared.TenantId;

/** Writes the audit log, with the same filters as the screen, as CSV. */
@Service
@RequiredArgsConstructor
public class CrmAuditExportService {
    private final CrmAuditEventRepository repository;
    private final UserRecipientResolver users;

    @Transactional(readOnly = true)
    public void exportCsv(TenantId tenantId, AuditEntity type, UUID actorId, LocalDate from, LocalDate to, Writer writer) throws IOException {
        AuditRules.checkRange(from, to);
        var spec = CrmAuditService.specification(tenantId, type, actorId, from, to);
        if (repository.count(spec) > AuditCsvRules.MAX_ROWS) throw new IllegalArgumentException(AuditCsvRules.tooMany());

        Map<UUID, String> names = new HashMap<>();
        writer.write(CsvRules.BOM);
        writer.write(AuditCsvRules.header());
        Sort order = Sort.by(Sort.Direction.DESC, "createdAt").and(Sort.by("id"));
        for (int page = 0; ; page++) {
            Page<CrmAuditEvent> chunk = repository.findAll(spec, PageRequest.of(page, AuditCsvRules.PAGE, order));
            for (CrmAuditEvent e : chunk.getContent()) {
                String who = e.getActorId() == null ? "" : names.computeIfAbsent(e.getActorId(),
                        id -> users.resolveUser(tenantId, id).map(r -> r.displayName() == null ? "" : r.displayName()).orElse("Former user"));
                writer.write(AuditCsvRules.line(new AuditCsvRules.Row(e.getCreatedAt(), who, e.getEntityType(), e.getEntityName(), e.getAction(), e.getDetail())));
            }
            if (!chunk.hasNext()) break;
        }
        writer.flush();
    }
}
