package za.co.handyflow.platform.accountant.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.accountant.application.internal.FicaProfileService;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.time.LocalDate;
import java.util.UUID;

/** Structured FICA risk profile and PEP checks. Sensitive: its own permissions. Records facts; never changes a rating. */
@RestController
@RequestMapping("/api/v1/accountant")
@RequiredArgsConstructor
@Tag(name = "Accountant - FICA risk profile")
public class AccountantFicaProfileController {

    private final FicaProfileService fica;

    public record PersonRequest(String pepStatus, String checkMethod, LocalDate checkedOn, String note) {}
    public record ReviewRequest(LocalDate nextReviewDue) {}
    public record ConfirmRequest(boolean accountableInstitution, String note) {}

    private static <T> ResponseEntity<ApiResponse<T>> ok(String m, T body) { return ResponseEntity.ok(ApiResponse.success(m, body)); }

    @GetMapping("/clients/{clientId}/fica-profile")
    @PreAuthorize("hasAuthority('ACCOUNTANT_FICA_PROFILE_READ')")
    @Operation(summary = "The client's FICA risk profile, the PEP check on each linked person, what needs attention, and the history")
    public ResponseEntity<ApiResponse<FicaProfileService.View>> view(@PathVariable UUID clientId) {
        return ok("Success", fica.view(TenantContext.getTenantIdAsObject(), clientId, LocalDate.now()));
    }

    @PutMapping("/clients/{clientId}/fica-profile")
    @PreAuthorize("hasAuthority('ACCOUNTANT_FICA_PROFILE_WRITE')")
    @Operation(summary = "Save business type, country, purpose, source of funds and whether beneficial owners are confirmed")
    public ResponseEntity<ApiResponse<FicaProfileService.View>> save(@PathVariable UUID clientId, @RequestBody FicaProfileService.Profile body) {
        return ok("Saved", fica.save(TenantContext.getTenantIdAsObject(), clientId, body, TenantContext.getCurrentUserId(), LocalDate.now()));
    }

    @PutMapping("/clients/{clientId}/fica-profile/people/{linkId}")
    @PreAuthorize("hasAuthority('ACCOUNTANT_FICA_PROFILE_WRITE')")
    @Operation(summary = "Record the PEP check for one linked person")
    public ResponseEntity<ApiResponse<FicaProfileService.View>> person(@PathVariable UUID clientId, @PathVariable UUID linkId, @RequestBody PersonRequest r) {
        return ok("Saved", fica.checkPerson(TenantContext.getTenantIdAsObject(), clientId, linkId, r.pepStatus(), r.checkMethod(), r.checkedOn(), r.note(), TenantContext.getCurrentUserId(), LocalDate.now()));
    }

    @PostMapping("/clients/{clientId}/fica-profile/review")
    @PreAuthorize("hasAuthority('ACCOUNTANT_FICA_PROFILE_WRITE')")
    @Operation(summary = "Record that the profile was reviewed today and set the next review date (default 12 months)")
    public ResponseEntity<ApiResponse<FicaProfileService.View>> review(@PathVariable UUID clientId, @RequestBody(required = false) ReviewRequest r) {
        return ok("Saved", fica.review(TenantContext.getTenantIdAsObject(), clientId, r == null ? null : r.nextReviewDue(), TenantContext.getCurrentUserId(), LocalDate.now()));
    }

    @GetMapping("/fica-settings")
    @PreAuthorize("hasAuthority('ACCOUNTANT_FICA_PROFILE_READ')")
    @Operation(summary = "Whether the practice has confirmed it is an accountable institution (null until confirmed)")
    public ResponseEntity<ApiResponse<FicaProfileService.Settings>> settings() {
        return ok("Success", fica.settings(TenantContext.getTenantIdAsObject().getValue()));
    }

    @PutMapping("/fica-settings")
    @PreAuthorize("hasAuthority('ACCOUNTANT_PRACTICE_MANAGE')")
    @Operation(summary = "Record whether the practice is an accountable institution under the FIC Act. Informational only")
    public ResponseEntity<ApiResponse<FicaProfileService.Settings>> confirm(@RequestBody ConfirmRequest r) {
        return ok("Saved", fica.confirm(TenantContext.getTenantIdAsObject().getValue(), r.accountableInstitution(), r.note(), TenantContext.getCurrentUserId()));
    }
}
