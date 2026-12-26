package za.co.handyflow.platform.usage.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.BusinessTime;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.usage.application.internal.UsageService;

import java.time.LocalDate;
import java.time.YearMonth;

@RestController
@RequestMapping("/api/v1/usage")
@RequiredArgsConstructor
@Tag(name = "Usage", description = "Basic usage visibility: what this business has used against its tier (report mode, nothing is blocked)")
public class UsageController {

    private final UsageService service;

    @GetMapping
    @PreAuthorize("hasAnyAuthority('BILLING_READ','BILLING_MANAGE','USER_INVITE')")
    @Operation(summary = "Invoices issued this month and seats in use against the tier limits. For people who run billing or invite users (not every signed-in person); limits are provisional")
    public ResponseEntity<ApiResponse<UsageService.Snapshot>> mine() {
        return ResponseEntity.ok(ApiResponse.success(service.snapshot(TenantContext.getTenantIdAsObject())));
    }

    @GetMapping("/meters")
    @PreAuthorize("hasAuthority('BILLING_READ')")
    @Operation(summary = "Everything the Usage screen shows for one month (YYYY-MM, this month when left out). A meter that nobody measures has no number")
    public ResponseEntity<ApiResponse<UsageService.Meters>> meters(@RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM") YearMonth period) {
        LocalDate today = LocalDate.now(BusinessTime.DEFAULT_ZONE);
        return ResponseEntity.ok(ApiResponse.success(service.meters(TenantContext.getTenantIdAsObject(), period == null ? YearMonth.from(today) : period, today)));
    }
}
