package za.co.handyflow.platform.invoicing.api;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.invoicing.application.internal.EmailBounceService;
import za.co.handyflow.platform.invoicing.application.internal.EmailBounceService.Bounce;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;

@RestController
@RequestMapping("/api/v1/invoicing/emails/bounces")
@RequiredArgsConstructor
public class EmailBounceController {

    private final EmailBounceService bounces;

    public record ReportBody(@NotBlank String email, String kind, String reason) {}
    public record ClearBody(@NotBlank String email) {}

    @GetMapping
    @PreAuthorize("hasAuthority('INVOICE_READ')")
    @Operation(summary = "Addresses customer mail has bounced from")
    public ResponseEntity<ApiResponse<List<Bounce>>> list() {
        return ResponseEntity.ok(ApiResponse.success(bounces.list(TenantContext.getTenantIdAsObject())));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('INVOICE_SEND')")
    @Operation(summary = "Report that mail to an address bounced (kind HARD, SOFT or COMPLAINT). Automatic mail to a HARD or COMPLAINT address stops")
    public ResponseEntity<ApiResponse<Void>> report(@RequestBody @jakarta.validation.Valid ReportBody b) {
        boolean ok = bounces.record(TenantContext.getTenantIdAsObject(), b.email(), b.kind() == null ? "HARD" : b.kind(), b.reason(), "STAFF", TenantContext.getCurrentUserId());
        if (!ok) throw new HandyFlowException("That is not an email address", HttpStatus.BAD_REQUEST, "INVALID_EMAIL");
        return ResponseEntity.ok(ApiResponse.success("Noted. Automatic emails to this address have stopped", null));
    }

    @PostMapping("/clear")
    @PreAuthorize("hasAuthority('INVOICE_SEND')")
    @Operation(summary = "Allow automatic mail to an address again")
    public ResponseEntity<ApiResponse<Void>> clear(@RequestBody @jakarta.validation.Valid ClearBody b) {
        bounces.clear(TenantContext.getTenantIdAsObject(), b.email());
        return ResponseEntity.ok(ApiResponse.success("This address will be emailed again", null));
    }
}
