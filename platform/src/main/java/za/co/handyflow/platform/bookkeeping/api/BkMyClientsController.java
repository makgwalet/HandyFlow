package za.co.handyflow.platform.bookkeeping.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.bookkeeping.application.internal.BkClientAccessService;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/bookkeeping/my-clients")
@RequiredArgsConstructor
@Tag(name = "Bookkeeping - my clients", description = "The clients the signed-in person is assigned to")
public class BkMyClientsController {

    private final BkClientAccessService access;
    private final FeatureGuard featureGuard;

    @GetMapping
    @PreAuthorize("hasAnyAuthority('BOOKKEEPING_READ','BOOKKEEPING_MANAGE','BOOKKEEPING_ADMIN')")
    @Operation(summary = "The ids of the clients the signed-in person is assigned to, in any role. Used to narrow the lists to 'my clients'; it grants no access.")
    public ResponseEntity<ApiResponse<List<UUID>>> mine() {
        featureGuard.requireModule("bookkeeping");
        return ResponseEntity.ok(ApiResponse.success(List.copyOf(access.assigned(TenantContext.getTenantIdAsObject(), TenantContext.getCurrentUserId()))));
    }
}
