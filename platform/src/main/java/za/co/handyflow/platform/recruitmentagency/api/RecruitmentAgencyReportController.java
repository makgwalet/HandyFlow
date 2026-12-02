package za.co.handyflow.platform.recruitmentagency.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.recruitmentagency.application.internal.RecruitmentAgencyReportService;
import za.co.handyflow.platform.recruitmentagency.dto.ReportDtos.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

/** Dashboard, daily pipeline, all-roles and all-invoices lists, and reports. Read only. */
@RestController
@RequestMapping("/api/v1/recruitment-agency")
@RequiredArgsConstructor
@Tag(name = "Recruitment Agency overview and reports", description = "What needs attention, and the numbers")
public class RecruitmentAgencyReportController {

    private static final String READ = "hasAnyAuthority('RECRUITMENTAGENCY_READ','RECRUITMENTAGENCY_MANAGE','RECRUITMENTAGENCY_ADMIN')";

    private final RecruitmentAgencyReportService service;
    private final FeatureGuard featureGuard;

    @GetMapping("/dashboard")
    @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<Dashboard>> dashboard() {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success(service.dashboard(TenantContext.getTenantIdAsObject())));
    }

    @GetMapping("/pipeline")
    @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<List<PipelineCard>>> pipeline() {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success(service.pipeline(TenantContext.getTenantIdAsObject())));
    }

    @GetMapping("/roles")
    @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<List<RoleRow>>> roles(@RequestParam(required = false) String status) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success(service.roles(TenantContext.getTenantIdAsObject(), status)));
    }

    @GetMapping("/invoices")
    @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<List<InvoiceRow>>> invoices(@RequestParam(required = false) String filter) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success(service.invoices(TenantContext.getTenantIdAsObject(), filter)));
    }

    @GetMapping("/reports")
    @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<List<ReportInfo>>> catalogue() {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success(RecruitmentAgencyReportService.CATALOGUE));
    }

    @GetMapping("/reports/{type}")
    @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<ReportTable>> report(@PathVariable String type,
                                                           @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                                           @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success(service.report(TenantContext.getTenantIdAsObject(), type, from, to)));
    }

    @GetMapping(value = "/reports/{type}/csv", produces = "text/csv")
    @PreAuthorize(READ)
    public ResponseEntity<byte[]> reportCsv(@PathVariable String type,
                                            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        featureGuard.requireModule("recruitmentagency");
        ReportTable t = service.report(TenantContext.getTenantIdAsObject(), type, from, to);
        // The leading byte-order mark makes Excel read the file as UTF-8.
        byte[] body = ("﻿" + RecruitmentAgencyReportService.toCsv(t)).getBytes(StandardCharsets.UTF_8);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"recruitment-" + type.replaceAll("[^a-z-]", "") + ".csv\"")
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8)).body(body);
    }
}
