package za.co.handyflow.platform.payrollbureau.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.payrollbureau.application.internal.PaySarsEvidenceService;
import za.co.handyflow.platform.payrollbureau.dto.PaySarsEvidenceDtos.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;
import java.util.UUID;

/** Proof of SARS filings: reference, acknowledgement, payment and outcome. */
@RestController
@RequestMapping("/api/v1/payroll-bureau/filing-evidence")
@RequiredArgsConstructor
@Tag(name = "Payroll Bureau Filing Evidence", description = "SARS filing proof")
public class PaySarsEvidenceController {

    private static final String READ_ANY = "hasAnyAuthority('PAYROLLBUREAU_READ','PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')";
    private static final String MANAGE_ANY = "hasAnyAuthority('PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')";

    private final PaySarsEvidenceService service;
    private final FeatureGuard featureGuard;

    @GetMapping
    @PreAuthorize(READ_ANY)
    @Operation(summary = "Filings due, overdue or recently filed, with the proof held for each")
    public ResponseEntity<ApiResponse<Overview>> overview() {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(service.overview(TenantContext.getTenantIdAsObject(), LocalDate.now(ZoneId.of("Africa/Johannesburg")))));
    }

    @PostMapping("/generate")
    @PreAuthorize(MANAGE_ANY)
    @Operation(summary = "Make the year's EMP201 and EMP501 deadlines for every client that lacks them")
    public ResponseEntity<ApiResponse<Map<String, Integer>>> generate(@RequestParam int year) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(Map.of("clients", service.generate(TenantContext.getTenantIdAsObject(), year))));
    }

    @PostMapping("/{deadlineId}/filing")
    @PreAuthorize(MANAGE_ANY)
    @Operation(summary = "Record the eFiling reference and the day it was filed")
    public ResponseEntity<ApiResponse<Void>> filing(@PathVariable UUID deadlineId, @Valid @RequestBody FilingRequest req) {
        featureGuard.requireModule("payrollbureau");
        service.recordFiling(TenantContext.getTenantIdAsObject(), deadlineId, TenantContext.getCurrentUserId(), req.reference(), req.filedOn());
        return ResponseEntity.ok(ApiResponse.success(null));
    }

    @PostMapping("/{deadlineId}/payment")
    @PreAuthorize(MANAGE_ANY)
    @Operation(summary = "Record the payment made to SARS")
    public ResponseEntity<ApiResponse<Void>> payment(@PathVariable UUID deadlineId, @Valid @RequestBody PaymentRequest req) {
        featureGuard.requireModule("payrollbureau");
        service.recordPayment(TenantContext.getTenantIdAsObject(), deadlineId, TenantContext.getCurrentUserId(), req.amount(), req.paidOn(), req.reference());
        return ResponseEntity.ok(ApiResponse.success(null));
    }

    @PostMapping("/{deadlineId}/outcome")
    @PreAuthorize(MANAGE_ANY)
    @Operation(summary = "Record SARS's outcome: accepted, queried or penalty")
    public ResponseEntity<ApiResponse<Void>> outcome(@PathVariable UUID deadlineId, @Valid @RequestBody OutcomeRequest req) {
        featureGuard.requireModule("payrollbureau");
        service.recordOutcome(TenantContext.getTenantIdAsObject(), deadlineId, TenantContext.getCurrentUserId(), req.outcome(), req.note());
        return ResponseEntity.ok(ApiResponse.success(null));
    }

    @PostMapping(value = "/{deadlineId}/files", consumes = "multipart/form-data")
    @PreAuthorize(MANAGE_ANY)
    @Operation(summary = "Upload an acknowledgement, proof of payment or other document (PDF, PNG or JPEG, up to 1 MB)")
    public ResponseEntity<ApiResponse<FileInfo>> upload(@PathVariable UUID deadlineId, @RequestParam String kind, @RequestParam("file") MultipartFile file) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(service.upload(TenantContext.getTenantIdAsObject(), deadlineId, TenantContext.getCurrentUserId(), kind, file)));
    }

    @GetMapping("/files/{fileId}/download")
    @PreAuthorize(READ_ANY)
    @Operation(summary = "Download an uploaded evidence file")
    public ResponseEntity<byte[]> download(@PathVariable UUID fileId) {
        featureGuard.requireModule("payrollbureau");
        Download d = service.download(TenantContext.getTenantIdAsObject(), fileId);
        return ResponseEntity.ok()
                .header("Content-Disposition", "attachment; filename=\"" + d.fileName() + "\"")
                .header("X-Content-Type-Options", "nosniff")
                .contentType(MediaType.parseMediaType(d.contentType() != null ? d.contentType() : "application/octet-stream"))
                .body(d.content());
    }
}
