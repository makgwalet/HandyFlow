package za.co.handyflow.platform.hr.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.hr.application.internal.TrainingReportService;
import za.co.handyflow.platform.hr.domain.model.TrainingReportRules;
import za.co.handyflow.platform.hr.dto.TrainingReportDtos;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

/** The training report worksheet. Gender and race make it sensitive: it needs the sensitive-records right as well as the reports right, and is never cached. */
@RestController
@RequestMapping("/api/v1/hr/training-report")
@RequiredArgsConstructor
@Tag(name = "Training report", description = "Training by occupational level, gender and race for the annual training report")
public class TrainingReportController {

    private static final String ACCESS = "hasAuthority('HR_SENSITIVE_READ') and hasAnyAuthority('HR_REPORT_READ','HR_MANAGE')";

    private final TrainingReportService service;

    @GetMapping
    @PreAuthorize(ACCESS)
    @Operation(summary = "People who took part in training in a period (at most a year), by level, gender and race, with hours and recorded cost")
    public ResponseEntity<ApiResponse<TrainingReportDtos.Worksheet>> report(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                                                            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ResponseEntity.ok().header("Cache-Control", "no-store").body(ApiResponse.success(service.screen(TenantContext.getTenantIdAsObject(), from, to)));
    }

    @GetMapping(value = "/file.csv", produces = "text/csv")
    @PreAuthorize(ACCESS)
    @Operation(summary = "The same, one line per person per session, as a CSV file with gender and race")
    public ResponseEntity<byte[]> csv(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        String body = service.csv(TenantContext.getTenantIdAsObject(), from, to);
        return ResponseEntity.ok().header("Content-Type", "text/csv; charset=utf-8").header("Cache-Control", "no-store")
                .header("Content-Disposition", "attachment; filename=\"" + TrainingReportRules.filename(from, to) + "\"").body(body.getBytes(StandardCharsets.UTF_8));
    }
}
