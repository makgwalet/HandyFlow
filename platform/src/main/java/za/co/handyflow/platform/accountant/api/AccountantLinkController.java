package za.co.handyflow.platform.accountant.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.accountant.application.internal.ClientLinkService;
import za.co.handyflow.platform.accountant.application.internal.ClientLinkService.Links;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.math.BigDecimal;
import java.util.UUID;

/** Ownership and office links between clients. Under /clients/{id}, so the client-access filter applies. */
@RestController
@RequestMapping("/api/v1/accountant")
@RequiredArgsConstructor
@Tag(name = "Accountant - ownership and office links")
public class AccountantLinkController {

    private final ClientLinkService links;

    public record AddLinkRequest(UUID holderClientId, String holderName, String kind, BigDecimal percent, String notes) {}

    @GetMapping("/clients/{clientId}/links")
    @PreAuthorize("hasAnyAuthority('ACCOUNTANT_CLIENT_READ', 'ACCOUNTANT_READ')")
    @Operation(summary = "Who holds, directs or benefits from this client, and what this client holds in others")
    public ResponseEntity<ApiResponse<Links>> get(@PathVariable UUID clientId) {
        return ResponseEntity.ok(ApiResponse.success("Success", links.forClient(TenantContext.getTenantIdAsObject(), clientId)));
    }

    @PostMapping("/clients/{clientId}/links")
    @PreAuthorize("hasAnyAuthority('ACCOUNTANT_CLIENT_WRITE', 'ACCOUNTANT_WRITE')")
    @Operation(summary = "Add a shareholder, director, trustee, beneficiary, member or partner to this client")
    public ResponseEntity<ApiResponse<Links>> add(@PathVariable UUID clientId, @RequestBody AddLinkRequest r) {
        return ResponseEntity.ok(ApiResponse.success("Link added", links.add(TenantContext.getTenantIdAsObject(), clientId,
                r.holderClientId(), r.holderName(), r.kind(), r.percent(), r.notes(), TenantContext.getCurrentUserId())));
    }

    @DeleteMapping("/client-links/{linkId}")
    @PreAuthorize("hasAnyAuthority('ACCOUNTANT_CLIENT_WRITE', 'ACCOUNTANT_WRITE')")
    @Operation(summary = "Remove a link")
    public ResponseEntity<ApiResponse<Links>> remove(@PathVariable UUID linkId) {
        return ResponseEntity.ok(ApiResponse.success("Link removed", links.remove(TenantContext.getTenantIdAsObject(), linkId, TenantContext.getCurrentUserId())));
    }
}
