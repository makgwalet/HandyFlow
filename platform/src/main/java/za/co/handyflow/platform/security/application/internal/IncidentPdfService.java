// security/application/internal/IncidentPdfService.java

package za.co.handyflow.platform.security.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.security.application.internal.documents.SecurityDocuments;
import za.co.handyflow.platform.security.dto.IncidentCaseDtos.EventItem;
import za.co.handyflow.platform.security.dto.IncidentResponse;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;

/**
 * The incident report: one incident, for SAPS case files, insurers and the client.
 *
 * <p>Marked CONFIDENTIAL (red band for high and critical incidents). Shows response times, the guard's narrative, the
 * case timeline, the evidence register and sign-off boxes. Printed through the shared HTML renderer; see
 * {@link SecurityDocuments#incident}.
 */
@Service
@RequiredArgsConstructor
public class IncidentPdfService {

    private final SecurityDocumentPrinter printer;

    public byte[] incidentPdf(IncidentResponse incident, TenantId tenantId) {
        return incidentPdf(incident, null, List.of(), List.of(), tenantId);
    }

    /** The full report: details, description, who is dealing with it, evidence files on record and the timeline. */
    public byte[] incidentPdf(IncidentResponse incident, String assignee, List<EventItem> events, List<String> evidenceNames, TenantId tenantId) {
        return printer.print(SecurityDocuments.incident(printer.context(tenantId), incident, assignee, events, evidenceNames));
    }
}
