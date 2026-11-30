package za.co.handyflow.platform.invoicing.api;

import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.invoicing.application.internal.OpeningDebtorsRules.Row;
import za.co.handyflow.platform.invoicing.application.internal.OpeningDebtorsService;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;

@RestController
@RequestMapping("/api/v1/invoicing/opening-debtors")
@RequiredArgsConstructor
public class OpeningDebtorsController {

    private final OpeningDebtorsService service;

    public record Body(List<Row> rows) {}

    @PostMapping("/preview")
    @PreAuthorize("hasAuthority('SETTINGS_MANAGE')")
    @Operation(summary = "Check a list of opening debtors without creating anything")
    public ResponseEntity<ApiResponse<OpeningDebtorsService.Preview>> preview(@RequestBody Body b) {
        return ResponseEntity.ok(ApiResponse.success(service.preview(TenantContext.getTenantIdAsObject(), b.rows())));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('SETTINGS_MANAGE')")
    @Operation(summary = "Create the opening debtors as issued invoices; nothing is posted to the ledger")
    public ResponseEntity<ApiResponse<OpeningDebtorsService.Done>> create(@RequestBody Body b) {
        return ResponseEntity.ok(ApiResponse.success(
                service.commit(TenantContext.getTenantIdAsObject(), b.rows(), TenantContext.getCurrentUserId())));
    }
}
