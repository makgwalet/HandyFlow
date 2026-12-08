package za.co.handyflow.platform.accountant.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.accountant.application.internal.UsageService;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.time.LocalDate;

/** How much of the Accountant module the practice uses. Counts only; no client details. Measures; limits nothing. */
@RestController
@RequestMapping("/api/v1/accountant/usage")
@RequiredArgsConstructor
@Tag(name = "Accountant - usage")
public class AccountantUsageController {

    private final UsageService usage;
    private final za.co.handyflow.platform.accountant.application.internal.AllClientsReportService allClients;

    @GetMapping
    @PreAuthorize("hasAuthority('ACCOUNTANT_PRACTICE_MANAGE')")
    @Operation(summary = "Usage today and by month (default 12 months): clients, staff, portal users, fee notes, documents and storage")
    public ResponseEntity<ApiResponse<UsageService.Report>> report(@RequestParam(defaultValue = "12") int months) {
        return ResponseEntity.ok(ApiResponse.success("Success", usage.report(TenantContext.getTenantIdAsObject(), months, LocalDate.now())));
    }

    @GetMapping("/all-clients")
    @PreAuthorize("hasAuthority('ACCOUNTANT_PRACTICE_MANAGE')")
    @Operation(summary = "Who can see every client of the practice, and through which role")
    public ResponseEntity<ApiResponse<za.co.handyflow.platform.accountant.application.internal.AllClientsReportService.Report>> allClients() {
        return ResponseEntity.ok(ApiResponse.success("Success", allClients.report(TenantContext.getTenantIdAsObject())));
    }
}
