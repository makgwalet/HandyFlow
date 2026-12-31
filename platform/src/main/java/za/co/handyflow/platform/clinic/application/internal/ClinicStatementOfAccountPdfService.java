package za.co.handyflow.platform.clinic.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.shared.document.RecordDocument;
import za.co.handyflow.platform.shared.document.DocumentRenderer;
import za.co.handyflow.platform.identity.TenantFacade;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.util.UUID;

/** The patient's statement, printed and emailed. What it says stands in {@link ClinicRecordPages}. */
@Slf4j
@Service
@RequiredArgsConstructor
public class ClinicStatementOfAccountPdfService {

    private final ClinicStatementOfAccountService statementService;
    private final TenantFacade tenantFacade;
    private final EmailService emailService;
    private final ClinicPatientRefundService refundService;
    private final DocumentRenderer printer;

    /**
     * FIX: "no PDF is ever emailed" gap — but statements are a rolled-up,
     * on-demand view, not tied to any single event, so unlike the visit
     * summary or lab result there's no sensible "automatic" trigger to
     * hang this off. This is a manual, staff-triggered send instead of an
     * automatic one — reuses generate() rather than duplicating the
     * render logic, so the emailed PDF is guaranteed identical to the
     * download.
     */
    public void emailStatement(TenantId tenantId, UUID patientId, LocalDate from, LocalDate to) {
        var statement = statementService.buildStatement(tenantId, patientId, from, to);
        if (statement.patientEmail() == null || statement.patientEmail().isBlank()) {
            throw new IllegalStateException("This patient has no email on file — statement not sent");
        }
        byte[] pdfBytes = generate(tenantId, patientId, from, to);
        String greetingName = statement.patientName() != null ? statement.patientName().split(" ")[0] : "there";
        String html = "<p>Dear " + greetingName + ",</p>"
                + "<p>Please find your statement of account attached.</p>"
                + "<p>If you have any questions, please contact the practice.</p>";
        emailService.sendWithAttachment(statement.patientEmail(), "Your statement of account", html,
                "statement-" + patientId + ".pdf", pdfBytes);
        log.info("Emailed statement of account patient={}", patientId);
    }

    public byte[] generate(TenantId tenantId, UUID patientId, LocalDate from, LocalDate to) {
        var statement = statementService.buildStatement(tenantId, patientId, from, to);
        String companyName = tenantFacade.findTenantDetails(tenantId).map(t -> t.companyName()).orElse("");

        return printer.pdf(RecordDocument.TEMPLATE, ClinicRecordPages.statement(ClinicRecordPages.brand(tenantFacade.findTenantDetails(tenantId).orElse(null), tenantFacade.findBrandColor(tenantId).orElse(null)), companyName, statement, StatementRefundRules.inPeriod(refundService.forPatient(tenantId, patientId), from, to), LocalDate.now()).model());
    }
}
