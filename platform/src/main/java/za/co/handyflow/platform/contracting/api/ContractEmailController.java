package za.co.handyflow.platform.contracting.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.contracting.application.internal.ContractEmailOutbox;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

/** What was emailed about a contract, whether it arrived, and a button to try again when it did not. Hidden contracts answer "not found" through the access check. */
@RestController
@RequestMapping("/api/v1/contracts/{contractId}/emails")
@RequiredArgsConstructor
@Tag(name = "Contract emails")
public class ContractEmailController {

    private static final String READ = "hasAnyAuthority('CONTRACTS_READ','CONTRACTS_MANAGE','CONTRACTS_ADMIN')";
    private static final String MANAGE = "hasAnyAuthority('CONTRACTS_MANAGE','CONTRACTS_ADMIN')";

    private final ContractEmailOutbox outbox;

    @GetMapping
    @PreAuthorize(READ)
    @Operation(summary = "Emails sent about this contract and how each one went")
    public ResponseEntity<ApiResponse<List<ContractEmailOutbox.Item>>> list(@PathVariable UUID contractId) {
        return ResponseEntity.ok(ApiResponse.success("Success", outbox.forContract(TenantContext.getTenantIdAsObject(), contractId)));
    }

    @PostMapping("/{emailId}/retry")
    @PreAuthorize(MANAGE)
    @Operation(summary = "Try again to send an email that could not be sent")
    public ResponseEntity<ApiResponse<Void>> retry(@PathVariable UUID contractId, @PathVariable UUID emailId) {
        outbox.retry(TenantContext.getTenantIdAsObject(), contractId, emailId);
        return ResponseEntity.ok(ApiResponse.success("Queued to send again", null));
    }
}
