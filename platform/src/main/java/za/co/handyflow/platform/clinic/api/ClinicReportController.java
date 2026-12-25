package za.co.handyflow.platform.clinic.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import za.co.handyflow.platform.clinic.application.internal.ClinicReportRules;
import za.co.handyflow.platform.clinic.application.internal.ClinicReportService;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

/** The practice reports (patch 1003). Totals only; reading only. */
@RestController
@RequestMapping("/api/v1/clinic/reports")
@Tag(name = "Clinic reports")
public class ClinicReportController {

    private final ClinicReportService reports;

    public ClinicReportController(ClinicReportService reports) { this.reports = reports; }

    @GetMapping
    @PreAuthorize("hasAuthority('CLINIC_REPORT_READ')")
    @Operation(summary = "The reports that can be opened")
    public ResponseEntity<ApiResponse<List<String>>> list() {
        return ResponseEntity.ok(ApiResponse.success("Success", ClinicReportService.KEYS));
    }

    @GetMapping("/{key}")
    @PreAuthorize("hasAuthority('CLINIC_REPORT_READ')")
    @Operation(summary = "One report for a period: takings, claim-outcomes, activity or debtors")
    public ResponseEntity<ApiResponse<ClinicReportRules.Table>> one(@PathVariable String key,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        var t = reports.report(TenantContext.getTenantIdAsObject(), key, from, to);
        return ResponseEntity.ok(ApiResponse.success("Success", t));
    }

    @GetMapping("/{key}/csv")
    @PreAuthorize("hasAuthority('CLINIC_REPORT_READ')")
    @Operation(summary = "The same report as a CSV file")
    public ResponseEntity<byte[]> csv(@PathVariable String key,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        var t = reports.report(TenantContext.getTenantIdAsObject(), key, from, to);
        byte[] body = ClinicReportRules.csv(t).getBytes(StandardCharsets.UTF_8);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + ClinicReportRules.fileName(t.key(), from, to) + "\"")
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(body);
    }
}
