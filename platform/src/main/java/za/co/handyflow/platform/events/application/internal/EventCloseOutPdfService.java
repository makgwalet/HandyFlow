package za.co.handyflow.platform.events.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.shared.document.RecordDocument;
import za.co.handyflow.platform.shared.document.DocumentRenderer;
import za.co.handyflow.platform.events.domain.model.Event;
import za.co.handyflow.platform.events.dto.CloseOutResponse;
import za.co.handyflow.platform.events.dto.RegistrationDashboardResponse;

import java.time.Instant;

/**
 * The downloadable close-out pack: one PDF that answers "how did the event go,
 * and is it finished?" — attendance reconciliation, registrations by tier,
 * budget vs actual, supplier balances, and the close-out checklist.
 * <p>
 * Deliberately contains NO guest names, emails or other personal information —
 * only counts and money — so it can be shared with finance, a client or a
 * board without the POPIA considerations the guest register carries. It is
 * rendered from the same CloseOutResponse and RegistrationDashboardResponse
 * the dashboards serve, so the PDF and the screens can never disagree.
 * <p>
 * An event that isn't COMPLETED yet still produces a pack, clearly stamped
 * as an interim position rather than a final one.
 */
@Service
@RequiredArgsConstructor
class EventCloseOutPdfService {

    private final DocumentRenderer printer;

    byte[] generate(Event event, RegistrationDashboardResponse registration, CloseOutResponse closeOut) {
        return printer.pdf(RecordDocument.TEMPLATE, EventRecordPages.closeOut(event, registration, closeOut, Instant.now()).model());
    }
}
