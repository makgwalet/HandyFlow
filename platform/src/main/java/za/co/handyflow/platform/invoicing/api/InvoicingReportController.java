package za.co.handyflow.platform.invoicing.api;

import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.invoicing.application.internal.DebtorsService;
import za.co.handyflow.platform.invoicing.application.internal.SalesReportRules;
import za.co.handyflow.platform.invoicing.application.internal.SalesReportService;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

/** Reports over the company's invoices. Read-only. */
@RestController
@RequestMapping("/api/v1/invoicing/reports")
@RequiredArgsConstructor
public class InvoicingReportController {

    private final DebtorsService debtors;
    private final SalesReportService sales;

    @GetMapping("/debtors")
    @PreAuthorize("hasAuthority('INVOICE_READ')")
    @Operation(summary = "Who owes the company money on open invoices, by how late it is, as at today")
    public ResponseEntity<ApiResponse<DebtorsService.Report>> debtors() {
        return ResponseEntity.ok(ApiResponse.success(debtors.report(TenantContext.getTenantIdAsObject())));
    }

    @GetMapping("/sales")
    @PreAuthorize("hasAuthority('INVOICE_READ')")
    @Operation(summary = "What was invoiced in a period, less credit notes, by month or by customer")
    public ResponseEntity<ApiResponse<SalesReportService.Report>> sales(
            @RequestParam(required = false) @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate from,
            @RequestParam(required = false) @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate to,
            @RequestParam(required = false) String groupBy) {
        return ResponseEntity.ok(ApiResponse.success(sales.report(TenantContext.getTenantIdAsObject(), from, to, SalesReportRules.GroupBy.parse(groupBy))));
    }
}
