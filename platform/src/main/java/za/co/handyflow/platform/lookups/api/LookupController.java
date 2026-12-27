package za.co.handyflow.platform.lookups.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import za.co.handyflow.platform.lookups.application.Lookups;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.ListPage;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

/** Which module a kind needs is in ModuleEntitlementPaths and in the provider (FeatureGuard); which right it needs is the provider's to say. */
@RestController
@RequestMapping("/api/v1/lookups")
@RequiredArgsConstructor
@Tag(name = "Lookups", description = "Records to choose from")
public class LookupController {

    private final Lookups lookups;

    @GetMapping("/{kind}")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Records to choose from: id, label, hint and status",
            description = "Kinds: customers, suppliers, employees, products, vehicles, accounts, patients. q searches, size is 20 unless given and at most 50, ids gives the records a form already holds. A nextCursor means there are more: ask for more letters")
    public ResponseEntity<ApiResponse<ListPage<Lookups.Item>>> find(@PathVariable String kind, @RequestParam(required = false) String q, @RequestParam(required = false) Integer size,
                                                                    @RequestParam(required = false) List<UUID> ids, Authentication who) {
        UUID user;
        try { user = UUID.fromString(who.getName()); } catch (IllegalArgumentException e) { user = null; }
        return ResponseEntity.ok(ApiResponse.success(lookups.find(kind, TenantContext.getTenantIdAsObject(),
                who.getAuthorities().stream().map(GrantedAuthority::getAuthority).collect(Collectors.toSet()), user, q, size, ids)));
    }
}
