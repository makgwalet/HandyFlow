package za.co.handyflow.platform.events.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.shared.document.RecordDocument;
import za.co.handyflow.platform.shared.document.DocumentRenderer;
import za.co.handyflow.platform.events.domain.model.Event;
import za.co.handyflow.platform.events.domain.model.EventGuest;

/**
 * EventTicketPdfService — branded, printable/shareable event ticket with
 * an embedded QR code. This closes the audit's highest-severity finding
 * for this module: guests were registered but had no way to actually
 * receive a usable ticket (HandyFlow BOS Discovery doc, Section 61/76,
 * the Events module review).
 * <p>
 * QR PAYLOAD: encodes EventGuest.qrCode directly — the same value
 * EventsService.checkIn() already looks up via
 * EventGuestRepository.findByQrCode(). No HMAC signing layer (unlike
 * Security's checkpoint QRs) — ticket fraud is a real but lower-stakes
 * risk here than a guard-post checkpoint, and check-in already marks a
 * ticket used, so a duplicate scan fails naturally. If that risk profile
 * changes, HMAC-signing the payload the same way Security does is the
 * proven pattern to copy.
 */
@Service
@RequiredArgsConstructor
public class EventTicketPdfService {

    private final DocumentRenderer printer;

    public byte[] generateTicket(Event event, EventGuest guest, String tierName) {
        return printer.pdf(RecordDocument.TEMPLATE, EventRecordPages.ticket(event, guest, tierName).model());
    }
}
