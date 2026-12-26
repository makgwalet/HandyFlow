package za.co.handyflow.platform.billing.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import za.co.handyflow.platform.billing.application.internal.MyAccessService;
import za.co.handyflow.platform.billing.dto.MyAccessResponse;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;

/** Open to every signed-in member of staff: the web needs it to decide which page to show, before it knows what the person may see. */
@RestController
@RequestMapping("/api/v1/me/access")
@RequiredArgsConstructor
@Tag(name = "My access", description = "What the signed-in person's company may open")
public class AccessController {

    private final MyAccessService access;

    @GetMapping
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Account state and modules for the signed-in person's company")
    public ResponseEntity<ApiResponse<MyAccessResponse>> mine(Authentication who) {
        // A portal login belongs to someone outside the company and has no company of its own.
        if (!TenantContext.hasTenant()) throw new HandyFlowException("Not available for this login", HttpStatus.FORBIDDEN, "NO_COMPANY");
        List<String> permissions = who == null ? List.of() : who.getAuthorities().stream().map(GrantedAuthority::getAuthority).sorted().toList();
        return ResponseEntity.ok(ApiResponse.success(access.of(TenantContext.getTenantIdAsObject(), permissions)));
    }
}
