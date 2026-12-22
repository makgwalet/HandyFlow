package za.co.handyflow.platform.hr.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.hr.domain.model.Emp201Rules;
import za.co.handyflow.platform.hr.domain.model.HrEmp201;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.document.DocumentRenderer;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;

/** The EMP201 summary PDF, printed through the shared HTML renderer with the tenant's branding. The layout is {@link Emp201Document}. */
@Slf4j
@Component
@RequiredArgsConstructor
public class Emp201PdfGenerator {

    private static final ZoneId SAST = za.co.handyflow.platform.shared.BusinessTime.DEFAULT_ZONE;

    private final DocumentRenderer renderer;
    private final HrDocumentContext context;

    /**
     * @param runLabel      the numbers of every pay run the return covers
     * @param employeeCount the people paid in those runs
     */
    public byte[] generate(TenantId tenantId, HrEmp201 e, String runLabel, int employeeCount) {
        HrDocumentContext.Context ctx = context.of(tenantId);
        LocalDate today = za.co.handyflow.platform.shared.BusinessTime.sastToday();
        Emp201Document.Print print = new Emp201Document.Print(e.getPeriodStart(), e.getPeriodEnd(), e.getDueDate(), e.getStatus(),
                Emp201Rules.overdue(e.getStatus(), e.getDueDate(), today), runLabel, employeeCount,
                e.getTotalPaye(), e.getTotalSdl(), e.getTotalUif(), e.getTotalEti(), e.getEtiCarried(), e.getTotalPayable(),
                e.getPaymentRef(), e.getSubmittedAt() == null ? null : e.getSubmittedAt().atZone(SAST).toLocalDate(),
                e.getPaidOn(), e.getPaidAmount(), today);
        byte[] pdf = renderer.pdf("hr-document", Map.of("html", Emp201Document.html(print, ctx.brand(), ctx.employer())));
        log.info("Generated EMP201 PDF period={} bytes={}", e.getPeriodEnd(), pdf.length);
        return pdf;
    }
}
