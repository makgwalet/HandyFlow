// security/application/internal/SiteAccessPdfService.java

package za.co.handyflow.platform.security.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.security.application.internal.documents.SecurityDocuments;
import za.co.handyflow.platform.security.dto.SiteAccessReport;
import za.co.handyflow.platform.shared.TenantId;

/**
 * The site access register for one site and month (A4 landscape): entries by type, then every person signed in with
 * company, vehicle, entry point, times in and out (company time), time on site and status, overstays in red.
 *
 * <p>Marked CONFIDENTIAL and carries a POPIA handling note. ID numbers never appear: {@code SiteAccessReport.EntryLine}
 * does not carry them. Printed through the shared HTML renderer; see {@link SecurityDocuments#siteAccess}.
 */
@Service
@RequiredArgsConstructor
public class SiteAccessPdfService {

    private final SecurityDocumentPrinter printer;

    public byte[] siteAccessPdf(SiteAccessReport report, TenantId tenantId) {
        return printer.print(SecurityDocuments.siteAccess(printer.context(tenantId), report));
    }
}
