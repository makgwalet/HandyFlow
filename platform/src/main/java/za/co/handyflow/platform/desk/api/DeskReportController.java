package za.co.handyflow.platform.desk.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.desk.application.internal.DeskReportService;
import za.co.handyflow.platform.desk.dto.DeskReportDtos.Report;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

/** Reports need DESK_MANAGE: they are for people who run the desk, and they only count what the person may see. */
@RestController
@RequestMapping("/api/v1/desk/reports")
@RequiredArgsConstructor
@Tag(name = "Desk reports")
public class DeskReportController {

    private final DeskReportService reports;

    @GetMapping
    @PreAuthorize("hasAuthority('DESK_MANAGE')")
    @Operation(summary = "Volume, SLA, backlog ageing and (Enterprise) response times, categories and workload")
    public ResponseEntity<ApiResponse<Report>> report(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                                      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ResponseEntity.ok(ApiResponse.success(reports.report(TenantContext.getTenantIdAsObject(), from, to)));
    }

    @GetMapping(value = "/tickets.csv", produces = "text/csv")
    @PreAuthorize("hasAuthority('DESK_MANAGE')")
    @Operation(summary = "Tickets created in the period as CSV (Enterprise)")
    public ResponseEntity<byte[]> csv(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        String body = reports.csv(TenantContext.getTenantIdAsObject(), from, to);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"desk-tickets.csv\"")
                .contentType(MediaType.parseMediaType("text/csv; charset=utf-8"))
                .body(body.getBytes(StandardCharsets.UTF_8));
    }
}
