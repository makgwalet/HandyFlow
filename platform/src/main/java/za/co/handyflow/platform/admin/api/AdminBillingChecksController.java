package za.co.handyflow.platform.admin.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.admin.application.internal.ModuleMismatchService;
import za.co.handyflow.platform.shared.ApiResponse;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin/billing-checks")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('ADMIN_PLAN_MANAGE')")
@Tag(name = "Admin Billing Checks", description = "Records of module access that disagree")
public class AdminBillingChecksController {

    private final ModuleMismatchService mismatches;

    public record CloseRequest(@NotEmpty @Size(max = 200) List<UUID> ids, @NotBlank @Size(min = 10, max = 500) String reason) {}

    @GetMapping("/module-mismatches")
    @PreAuthorize("hasAuthority('ADMIN_BILLING_READ')")
    @Operation(summary = "Modules a company still has although they were cancelled, suspended or out of trial — changes nothing")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> moduleMismatches() {
        return ResponseEntity.ok(ApiResponse.success(mismatches.list()));
    }

    @PostMapping("/module-mismatches/close")
    @PreAuthorize("hasAuthority('ADMIN_PLAN_MANAGE')")
    @Operation(summary = "Close the rows picked from the report — each is checked again, with a reason, and audited")
    public ResponseEntity<ApiResponse<Integer>> closeMismatches(@Valid @RequestBody CloseRequest req, Authentication auth, HttpServletRequest http) {
        String email = auth.getDetails() instanceof Map<?, ?> d && d.get("email") instanceof String e ? e : "unknown-admin";
        int closed = mismatches.close(req.ids(), req.reason(), UUID.fromString(auth.getPrincipal().toString()), email, http.getRemoteAddr());
        return ResponseEntity.ok(ApiResponse.success(closed + " closed", closed));
    }
}
