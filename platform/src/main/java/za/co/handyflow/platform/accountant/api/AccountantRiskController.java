package za.co.handyflow.platform.accountant.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.accountant.application.internal.ClientRiskService;
import za.co.handyflow.platform.accountant.application.internal.ClientRiskService.Assessment;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantContext;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Suggested client risk ratings. Read-only: the rating itself is still changed by editing the client. */
@RestController
@RequestMapping("/api/v1/accountant")
@RequiredArgsConstructor
@Tag(name = "Accountant - client risk")
public class AccountantRiskController {

    private final ClientRiskService risk;

    /** PEP and country count toward the suggestion only for people who may see the FICA profile. */
    private static boolean mayUseProfile() {
        var a = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        return a != null && a.getAuthorities().stream().anyMatch(g -> "ACCOUNTANT_FICA_PROFILE_READ".equals(g.getAuthority()));
    }

    @GetMapping("/clients/{clientId}/risk-assessment")
    @PreAuthorize("hasAnyAuthority('ACCOUNTANT_CLIENT_READ', 'ACCOUNTANT_READ')")
    @Operation(summary = "Suggested risk rating for one client, with the reasons. It never changes the rating.")
    public ResponseEntity<ApiResponse<Assessment>> one(@PathVariable UUID clientId) {
        return ResponseEntity.ok(ApiResponse.success("Success", risk.forClient(TenantContext.getTenantIdAsObject(), clientId, LocalDate.now(), mayUseProfile())
                .orElseThrow(() -> new ResourceNotFoundException("Client", clientId.toString()))));
    }

    @GetMapping("/risk-assessments")
    @PreAuthorize("hasAnyAuthority('ACCOUNTANT_CLIENT_READ', 'ACCOUNTANT_READ')")
    @Operation(summary = "Suggested risk rating for every client you can see")
    public ResponseEntity<ApiResponse<List<Assessment>>> all() {
        return ResponseEntity.ok(ApiResponse.success("Success", risk.all(TenantContext.getTenantIdAsObject(), LocalDate.now(), mayUseProfile())));
    }

    @PostMapping("/clients/{clientId}/risk-assessment/record")
    @PreAuthorize("hasAuthority('ACCOUNTANT_FICA_PROFILE_WRITE')")
    @Operation(summary = "Record today's assessment, with the rule version it used. Kept as it was; never changes the client's rating")
    public ResponseEntity<ApiResponse<ClientRiskService.Recorded>> record(@PathVariable UUID clientId) {
        return ResponseEntity.ok(ApiResponse.success("Recorded", risk.record(TenantContext.getTenantIdAsObject(), clientId, TenantContext.getCurrentUserId(), LocalDate.now())));
    }

    @GetMapping("/clients/{clientId}/risk-assessment/history")
    @PreAuthorize("hasAuthority('ACCOUNTANT_FICA_PROFILE_READ')")
    @Operation(summary = "Recorded assessments for the client, newest first, each with the rule version it used")
    public ResponseEntity<ApiResponse<List<ClientRiskService.Recorded>>> history(@PathVariable UUID clientId) {
        return ResponseEntity.ok(ApiResponse.success("Success", risk.history(TenantContext.getTenantIdAsObject(), clientId, LocalDate.now())));
    }
}
