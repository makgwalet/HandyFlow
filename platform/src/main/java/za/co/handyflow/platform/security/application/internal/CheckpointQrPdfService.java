// security/application/internal/CheckpointQrPdfService.java

package za.co.handyflow.platform.security.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.security.application.internal.documents.QrCodes;
import za.co.handyflow.platform.security.application.internal.documents.SecDocModels.QrLabel;
import za.co.handyflow.platform.security.application.internal.documents.SecurityDocuments;
import za.co.handyflow.platform.security.domain.model.Checkpoint;
import za.co.handyflow.platform.security.domain.model.Site;
import za.co.handyflow.platform.shared.TenantId;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Printable checkpoint labels, with QR codes drawn by ZXing (no iText).
 *
 * <p>Every code printed here is the fully signed payload ({@link CheckpointScanService#generateQrPayload}), whether or
 * not the site enforces signatures yet, so labels never need reprinting when it does. Labels are numbered in patrol
 * order (sort order, then name), and a single label carries the same number it has on the site sheet.
 *
 * <p>Two prints: one large label (after regenerating a compromised code) and a site sheet of cut-out labels, two per
 * row. {@link #qrImagePng} gives the bare code for the admin screens.
 */
@Service
@RequiredArgsConstructor
public class CheckpointQrPdfService {

    /** Pixels per label image; module edges stay sharp because each module is a whole block of pixels. */
    private static final int LABEL_PX = 600;

    private final SecurityDocumentPrinter printer;
    private final CheckpointScanService   checkpointScanService;

    /** One large label, e.g. right after regenerating a compromised code. */
    public byte[] singleCheckpointPdf(Checkpoint checkpoint, TenantId tenantId) {
        List<Checkpoint> order = patrolOrder(checkpoint.getSite());
        int number = order.indexOf(checkpoint) + 1;
        if (number <= 0) number = 1;
        return printer.print(SecurityDocuments.checkpointLabel(printer.context(tenantId), label(checkpoint, number)));
    }

    /** Every active checkpoint at the site, as cut-out labels in patrol order. */
    public byte[] siteQrSheetPdf(Site site, TenantId tenantId) {
        List<Checkpoint> order = patrolOrder(site);
        List<QrLabel> labels = new ArrayList<>();
        for (int i = 0; i < order.size(); i++) labels.add(label(order.get(i), i + 1));
        return printer.print(SecurityDocuments.checkpointSheet(printer.context(tenantId), site.getName(), labels));
    }

    /**
     * The bare code as a PNG for the admin screens. Made on the server so the signed payload never goes to a
     * third-party QR service in the browser.
     */
    public byte[] qrImagePng(Checkpoint checkpoint) {
        return QrCodes.png(checkpointScanService.generateQrPayload(checkpoint), 300);
    }

    private QrLabel label(Checkpoint c, int number) {
        String payload = checkpointScanService.generateQrPayload(c);
        return new QrLabel(number, c.getName(), c.getDescription(), c.getSite().getName(),
                QrCodes.dataUri(payload, LABEL_PX), c.getNfcTagUid() != null && !c.getNfcTagUid().isBlank());
    }

    static List<Checkpoint> patrolOrder(Site site) {
        List<Checkpoint> out = new ArrayList<>(site.getCheckpoints().stream().filter(Checkpoint::isActive).toList());
        out.sort(Comparator.comparingInt(Checkpoint::getSortOrder)
                .thenComparing(Checkpoint::getName, Comparator.nullsLast(String::compareToIgnoreCase)));
        return out;
    }
}
