package za.co.handyflow.platform.accountant.application.internal;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.accountant.application.internal.DocumentChecklistRules.Item;
import za.co.handyflow.platform.accountant.application.internal.DocumentChecklistRules.Row;
import za.co.handyflow.platform.accountant.dto.CreateDocumentRequestRequest;
import za.co.handyflow.platform.accountant.dto.DocumentRequestResponse;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.sql.Date;
import java.time.LocalDate;
import java.util.*;

/** The checklist for a client and financial year, and a request for what is still missing. Reads file names and request lines only. */
@Service
@RequiredArgsConstructor
public class DocumentChecklistService {

    public record Checklist(UUID clientId, int year, String entityType, boolean vatRegistered, List<Row> items, int missing, int requested, int received) {}

    private final JdbcTemplate jdbc;
    private final ClientAccessService access;
    private final AccDocumentRequestService requests;
    private final ObjectMapper mapper;

    @Transactional(readOnly = true)
    public Checklist checklist(TenantId tenantId, UUID clientId, Integer year, LocalDate today) {
        access.require(tenantId, clientId);
        UUID t = tenantId.getValue();
        String[] c = new String[2];
        int[] yearEnd = {12};
        jdbc.query("SELECT entity_type, vat_number, year_end_month FROM acc_clients WHERE id = ? AND tenant_id = ? AND deleted_at IS NULL",
                rs -> { c[0] = rs.getString(1); c[1] = rs.getString(2); yearEnd[0] = rs.getInt(3); }, clientId, t);
        if (c[0] == null) throw new ResourceNotFoundException("Client", clientId.toString());
        int fy = year != null ? year : DocumentChecklistRules.defaultYear(yearEnd[0], today);
        boolean vat = c[1] != null && !c[1].isBlank();
        List<Item> items = DocumentChecklistRules.checklistFor(c[0], vat);

        List<String> files = jdbc.query("SELECT f.file_name FROM acc_workpaper_files f JOIN acc_workpaper_folders d ON d.id = f.folder_id WHERE f.tenant_id = ? AND f.client_id = ? AND d.engagement_year = ?",
                (rs, i) -> rs.getString(1), t, clientId, fy);
        LocalDate from = EngagementRules.start(yearEnd[0], fy);
        List<String> open = new ArrayList<>(), done = new ArrayList<>();
        jdbc.query("SELECT status, description, items FROM acc_document_requests WHERE tenant_id = ? AND client_id = ? AND created_at >= ? AND status <> 'CANCELLED'", rs -> {
            List<String> lines = lines(rs.getString(2), rs.getString(3));
            ("COMPLETE".equals(rs.getString(1)) ? done : open).addAll(lines);
        }, t, clientId, Date.valueOf(from));

        List<Row> rows = DocumentChecklistRules.coverage(items, files, open, done);
        int m = (int) rows.stream().filter(r -> DocumentChecklistRules.MISSING.equals(r.status())).count();
        int q = (int) rows.stream().filter(r -> DocumentChecklistRules.REQUESTED.equals(r.status())).count();
        return new Checklist(clientId, fy, c[0], vat, rows, m, q, rows.size() - m - q);
    }

    /** One document request listing what is still missing for the year. Does nothing when nothing is missing. */
    @Transactional
    public DocumentRequestResponse requestMissing(TenantId tenantId, UUID clientId, Integer year, LocalDate dueDate, List<String> onlyKeys, UUID by, LocalDate today) {
        Checklist cl = checklist(tenantId, clientId, year, today);
        List<String> labels = cl.items().stream()
                .filter(r -> DocumentChecklistRules.MISSING.equals(r.status()) && (onlyKeys == null || onlyKeys.isEmpty() || onlyKeys.contains(r.key())))
                .map(Row::label).toList();
        if (labels.isEmpty()) throw new HandyFlowException("Nothing is missing, so there is nothing to ask the client for.", HttpStatus.CONFLICT, "NOTHING_MISSING");
        if (dueDate != null && dueDate.isBefore(today)) throw new HandyFlowException("The due date cannot be in the past.", HttpStatus.BAD_REQUEST, "BAD_DUE_DATE");
        return requests.createRequest(tenantId, clientId, new CreateDocumentRequestRequest("Documents for the " + cl.year() + " financial year", labels, dueDate, null), by);
    }

    private List<String> lines(String description, String itemsJson) {
        List<String> out = new ArrayList<>();
        if (description != null) out.add(description);
        try {
            if (itemsJson != null && !itemsJson.isBlank()) for (Object o : mapper.readValue(itemsJson, List.class)) out.add(String.valueOf(o));
        } catch (Exception e) { /* an unreadable items column is simply not matched */ }
        return out;
    }
}
