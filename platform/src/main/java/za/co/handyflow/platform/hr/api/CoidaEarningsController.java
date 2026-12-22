package za.co.handyflow.platform.hr.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.hr.application.internal.CoidaEarningsService;
import za.co.handyflow.platform.hr.domain.model.CoidaEarningsRules;
import za.co.handyflow.platform.hr.dto.CoidaEarningsDtos;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;

/** The Compensation Fund earnings worksheet. Everyone's pay, and in the file their ID numbers: for people who may export payroll, never cached. */
@RestController
@RequestMapping("/api/v1/hr/coida")
@RequiredArgsConstructor
@Tag(name = "COIDA earnings", description = "Earnings worksheet for the Compensation Fund return")
public class CoidaEarningsController {

    private static final String EXPORT = "T(za.co.handyflow.platform.hr.application.internal.PayrollAccess).canExport(authentication)";

    private final CoidaEarningsService service;

    @GetMapping("/earnings")
    @PreAuthorize(EXPORT)
    @Operation(summary = "Earnings paid per person from 1 March to the end of February (the year the February is in), held to the maximum given")
    public ResponseEntity<ApiResponse<CoidaEarningsDtos.Worksheet>> earnings(@RequestParam int year, @RequestParam BigDecimal maximum) {
        return ResponseEntity.ok().header("Cache-Control", "no-store").body(ApiResponse.success(service.screen(TenantContext.getTenantIdAsObject(), year, maximum)));
    }

    @GetMapping(value = "/earnings.csv", produces = "text/csv")
    @PreAuthorize(EXPORT)
    @Operation(summary = "The same as a CSV file with ID and passport numbers")
    public ResponseEntity<byte[]> csv(@RequestParam int year, @RequestParam BigDecimal maximum) {
        String body = service.csv(TenantContext.getTenantIdAsObject(), year, maximum);
        return ResponseEntity.ok().header("Content-Type", "text/csv; charset=utf-8").header("Cache-Control", "no-store")
                .header("Content-Disposition", "attachment; filename=\"" + CoidaEarningsRules.filename(year) + "\"").body(body.getBytes(StandardCharsets.UTF_8));
    }
}
