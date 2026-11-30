package za.co.handyflow.platform.invoicing.api;

import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.invoicing.application.internal.StatementBatchService;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Month-end statements by email: preview who would get one, then send. Staff only (an API key cannot reach this path). */
@RestController
@RequestMapping("/api/v1/invoicing/statements")
@RequiredArgsConstructor
public class StatementBatchController {

    private final StatementBatchService service;

    public record SendBody(LocalDate periodTo, List<UUID> customerIds) {}

    @GetMapping("/preview")
    @PreAuthorize("hasAuthority('INVOICE_SEND')")
    @Operation(summary = "Who would get a statement as at the date, and who is skipped and why")
    public ResponseEntity<ApiResponse<StatementBatchService.Preview>> preview(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate periodTo) {
        return ResponseEntity.ok(ApiResponse.success(service.preview(TenantContext.getTenantIdAsObject(), TenantContext.getCurrentUserId(), periodTo, Set.of())));
    }

    @PostMapping("/send")
    @PreAuthorize("hasAuthority('INVOICE_SEND')")
    @Operation(summary = "Email statements as at the date to everyone who should get one (or only the customers listed)")
    public ResponseEntity<ApiResponse<StatementBatchService.Result>> send(@RequestBody SendBody body) {
        Set<UUID> picked = body.customerIds() == null ? Set.of() : new HashSet<>(body.customerIds());
        return ResponseEntity.ok(ApiResponse.success(service.send(TenantContext.getTenantIdAsObject(), TenantContext.getCurrentUserId(), body.periodTo(), picked)));
    }
}
