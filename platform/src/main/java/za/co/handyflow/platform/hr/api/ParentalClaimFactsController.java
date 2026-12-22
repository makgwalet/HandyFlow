package za.co.handyflow.platform.hr.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.hr.application.internal.ParentalClaimFactsService;
import za.co.handyflow.platform.shared.TenantContext;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** The UIF claim fact sheet for one person. ID number and pay: sensitive HR read, HR manage and the right to read payroll; never cached. */
@RestController
@RequestMapping("/api/v1/hr/parental-claim-facts")
@RequiredArgsConstructor
@Tag(name = "UIF claim facts", description = "A checklist of facts for a UIF parental, maternity or paternity claim")
public class ParentalClaimFactsController {

    private static final String ACCESS = "hasAuthority('HR_SENSITIVE_READ') and hasAuthority('HR_MANAGE') and T(za.co.handyflow.platform.hr.application.internal.PayrollAccess).canRead(authentication)";

    private final ParentalClaimFactsService service;

    @GetMapping(value = "/{employeeId}/file.csv", produces = "text/csv")
    @PreAuthorize(ACCESS)
    @Operation(summary = "Leave requests and recent payslips for one person, with their ID number, as a CSV file")
    public ResponseEntity<byte[]> file(@PathVariable UUID employeeId, @RequestParam(defaultValue = "12") int months) {
        var tenant = TenantContext.getTenantIdAsObject();
        String body = service.csv(tenant, employeeId, months);
        return ResponseEntity.ok().header("Content-Type", "text/csv; charset=utf-8").header("Cache-Control", "no-store")
                .header("Content-Disposition", "attachment; filename=\"" + service.filename(tenant, employeeId) + "\"").body(body.getBytes(StandardCharsets.UTF_8));
    }
}
