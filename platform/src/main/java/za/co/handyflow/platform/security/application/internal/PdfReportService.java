// security/application/internal/PdfReportService.java

package za.co.handyflow.platform.security.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.security.application.internal.documents.SecurityDocuments;
import za.co.handyflow.platform.security.dto.GuardAttendanceReport;
import za.co.handyflow.platform.security.dto.MonthlySummaryReport;
import za.co.handyflow.platform.security.dto.SiteCoverageReport;
import za.co.handyflow.platform.shared.TenantId;

/**
 * The three management reports as PDFs: site coverage (for the client), guard attendance (for the guard's file) and the
 * monthly summary across all sites (for management).
 *
 * <p>Each opens with headline figures, shows shift coverage, patrols and incidents as coloured bars, flags sites and
 * shifts that fell short, and ends with sign-off boxes. Months and times are the company's (the figures come from
 * {@code ReportingService}, which already decides months in the company zone). Printed through the shared HTML renderer;
 * see {@link SecurityDocuments}.
 */
@Service
@RequiredArgsConstructor
public class PdfReportService {

    private final SecurityDocumentPrinter printer;

    public byte[] siteCoveragePdf(SiteCoverageReport report, TenantId tenantId) {
        return printer.print(SecurityDocuments.siteCoverage(printer.context(tenantId), report));
    }

    public byte[] guardAttendancePdf(GuardAttendanceReport report, TenantId tenantId) {
        return printer.print(SecurityDocuments.guardAttendance(printer.context(tenantId), report));
    }

    public byte[] monthlySummaryPdf(MonthlySummaryReport report, TenantId tenantId) {
        return printer.print(SecurityDocuments.monthlySummary(printer.context(tenantId), report));
    }
}
