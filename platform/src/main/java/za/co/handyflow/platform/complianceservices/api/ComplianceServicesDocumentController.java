package za.co.handyflow.platform.complianceservices.api;

import za.co.handyflow.platform.shared.BusinessTime;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.complianceservices.application.internal.CsClientDocumentService;
import za.co.handyflow.platform.complianceservices.application.internal.CsExportService;
import za.co.handyflow.platform.shared.TenantContext;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.UUID;

/** Downloads: the client quote PDF, the client status report PDF, and CSV lists of clients and deadlines. All read-only. */
@RestController
@RequestMapping("/api/v1/compliance-services")
@RequiredArgsConstructor
@Tag(name = "Compliance Services - Documents", description = "Branded PDFs for clients and CSV exports")
public class ComplianceServicesDocumentController {

    private static final String READ = "hasAnyAuthority('COMPLIANCE_SERVICES_READ','COMPLIANCE_SERVICES_MANAGE','COMPLIANCE_SERVICES_ADMIN')";
    private static final MediaType CSV = new MediaType("text", "csv", StandardCharsets.UTF_8);

    private final CsClientDocumentService documents;
    private final CsExportService exports;
    private final FeatureGuard featureGuard;

    @GetMapping("/clients/{clientId}/quotes/{id}/pdf")
    @PreAuthorize(READ)
    public ResponseEntity<byte[]> quotePdf(@PathVariable UUID clientId, @PathVariable UUID id) {
        featureGuard.requireModule("complianceservices");
        return pdf(documents.quote(TenantContext.getTenantIdAsObject(), clientId, id, LocalDate.now(BusinessTime.DEFAULT_ZONE)));
    }

    @GetMapping("/clients/{clientId}/status-report.pdf")
    @PreAuthorize(READ)
    public ResponseEntity<byte[]> statusReport(@PathVariable UUID clientId) {
        featureGuard.requireModule("complianceservices");
        return pdf(documents.statusReport(TenantContext.getTenantIdAsObject(), clientId, LocalDate.now(BusinessTime.DEFAULT_ZONE)));
    }

    @GetMapping("/clients/export.csv")
    @PreAuthorize(READ)
    public ResponseEntity<byte[]> clientsCsv(@RequestParam(required = false) String status) {
        featureGuard.requireModule("complianceservices");
        return csv(exports.clientsCsv(TenantContext.getTenantIdAsObject(), status == null || status.isBlank() ? null : status), "clients-" + LocalDate.now(BusinessTime.DEFAULT_ZONE) + ".csv");
    }

    @GetMapping("/deadlines/export.csv")
    @PreAuthorize(READ)
    public ResponseEntity<byte[]> deadlinesCsv() {
        featureGuard.requireModule("complianceservices");
        return csv(exports.deadlinesCsv(TenantContext.getTenantIdAsObject(), LocalDate.now(BusinessTime.DEFAULT_ZONE)), "deadlines-" + LocalDate.now(BusinessTime.DEFAULT_ZONE) + ".csv");
    }

    private static ResponseEntity<byte[]> pdf(CsClientDocumentService.Pdf p) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + p.fileName() + "\"")
                .header(HttpHeaders.CACHE_CONTROL, "no-cache, no-store, must-revalidate").contentLength(p.bytes().length).body(p.bytes());
    }

    private static ResponseEntity<byte[]> csv(String text, String name) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        return ResponseEntity.ok().contentType(CSV)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + name + "\"")
                .header(HttpHeaders.CACHE_CONTROL, "no-cache, no-store, must-revalidate").contentLength(bytes.length).body(bytes);
    }
}
