package za.co.handyflow.platform.payrollbureau.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.payrollbureau.application.internal.PayReportPdfGenerator;
import za.co.handyflow.platform.payrollbureau.application.internal.PayReportService;
import za.co.handyflow.platform.payrollbureau.domain.rules.ReportRules;
import za.co.handyflow.platform.payrollbureau.dto.PayReportDtos.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantContext;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** The reports catalogue, for bureau staff. */
@RestController
@RequestMapping("/api/v1/payroll-bureau/reports")
@RequiredArgsConstructor
@Tag(name = "Payroll Bureau Reports", description = "Payroll cost, statutory totals, leave balances, workload")
public class PayReportController {

    private static final String READ_ANY = "hasAnyAuthority('PAYROLLBUREAU_READ','PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')";

    private final PayReportService service;
    private final PayReportPdfGenerator pdf;
    private final FeatureGuard featureGuard;

    @GetMapping
    @PreAuthorize(READ_ANY)
    @Operation(summary = "The reports that can be run")
    public ResponseEntity<ApiResponse<List<Info>>> catalogue() {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(service.catalogue()));
    }

    @GetMapping("/{key}")
    @PreAuthorize(READ_ANY)
    @Operation(summary = "Run a report and return its table")
    public ResponseEntity<ApiResponse<Report>> run(@PathVariable String key,
                                                   @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                                   @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                                   @RequestParam(required = false) UUID clientId) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(service.run(TenantContext.getTenantIdAsObject(), key, from, to, clientId)));
    }

    @GetMapping("/{key}/download")
    @PreAuthorize(READ_ANY)
    @Operation(summary = "Run a report and download it as CSV or PDF")
    public ResponseEntity<byte[]> download(@PathVariable String key, @RequestParam String format,
                                           @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                           @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                           @RequestParam(required = false) UUID clientId) {
        featureGuard.requireModule("payrollbureau");
        String f = format == null ? "" : format.toLowerCase();
        if (!f.equals("csv") && !f.equals("pdf")) throw new HandyFlowException("Choose csv or pdf.", HttpStatus.BAD_REQUEST, "INVALID_FORMAT");
        Report r = service.run(TenantContext.getTenantIdAsObject(), key, from, to, clientId);
        byte[] body;
        MediaType type;
        if (f.equals("csv")) {
            List<List<Object>> rows = new java.util.ArrayList<>(r.rows());
            if (r.totals() != null) rows.add(r.totals());
            // a byte order mark makes Excel read the file as UTF-8
            body = ("﻿" + ReportRules.csv(r.columns().stream().map(Column::label).toList(), rows)).getBytes(StandardCharsets.UTF_8);
            type = MediaType.parseMediaType("text/csv; charset=UTF-8");
        } else {
            body = pdf.render(r);
            type = MediaType.APPLICATION_PDF;
        }
        return ResponseEntity.ok()
                .header("Content-Disposition", "attachment; filename=\"" + ReportRules.fileName(key, from, to, f) + "\"")
                .header("X-Content-Type-Options", "nosniff")
                .contentType(type)
                .body(body);
    }
}
