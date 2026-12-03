package za.co.handyflow.platform.accountant.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.accountant.application.internal.ClientPeriodService;
import za.co.handyflow.platform.accountant.application.internal.ClientPeriodService.MonthRow;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Closing and reopening a client's accounting months. Under /clients/{id}, so the client-access filter applies. */
@RestController
@RequestMapping("/api/v1/accountant/clients/{clientId}/periods")
@RequiredArgsConstructor
@Tag(name = "Accountant - client months")
public class AccountantPeriodController {

    private final ClientPeriodService periods;

    public record ReopenRequest(String reason) {}

    @GetMapping
    @PreAuthorize("hasAnyAuthority('ACCOUNTANT_FINANCE_READ', 'ACCOUNTANT_READ')")
    @Operation(summary = "The twelve months of a year for this client: open or closed, and journals not yet posted")
    public ResponseEntity<ApiResponse<List<MonthRow>>> months(@PathVariable UUID clientId, @RequestParam int year) {
        return ResponseEntity.ok(ApiResponse.success("Success", periods.months(TenantContext.getTenantIdAsObject(), clientId, year)));
    }

    @PostMapping("/{year}/{month}/close")
    @PreAuthorize("hasAuthority('ACCOUNTANT_PERIOD_CLOSE')")
    @Operation(summary = "Close a month after its last day, once every journal in it is posted. A closed month takes no new journals.")
    public ResponseEntity<ApiResponse<MonthRow>> close(@PathVariable UUID clientId, @PathVariable int year, @PathVariable int month) {
        return ResponseEntity.ok(ApiResponse.success("Month closed", periods.close(
                TenantContext.getTenantIdAsObject(), clientId, year, month, TenantContext.getCurrentUserId(), LocalDate.now())));
    }

    @PostMapping("/{year}/{month}/reopen")
    @PreAuthorize("hasAuthority('ACCOUNTANT_PERIOD_REOPEN')")
    @Operation(summary = "Reopen a closed month, with the reason. Refused while the financial year is signed off.")
    public ResponseEntity<ApiResponse<MonthRow>> reopen(@PathVariable UUID clientId, @PathVariable int year, @PathVariable int month,
                                                        @RequestBody ReopenRequest req) {
        return ResponseEntity.ok(ApiResponse.success("Month reopened", periods.reopen(
                TenantContext.getTenantIdAsObject(), clientId, year, month, req != null ? req.reason() : null,
                TenantContext.getCurrentUserId())));
    }
}
