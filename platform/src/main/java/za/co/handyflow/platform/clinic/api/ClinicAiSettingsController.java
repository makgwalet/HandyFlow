package za.co.handyflow.platform.clinic.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.clinic.application.internal.ClinicAiSettingsService;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

/** The practice's switch for AI help with lab results (off by default). */
@RestController
@RequestMapping("/api/v1/clinic/ai-settings")
@RequiredArgsConstructor
@Tag(name = "Clinic - AI settings", description = "Practice switch for AI help with lab results")
public class ClinicAiSettingsController {

    private final ClinicAiSettingsService service;

    public record Request(@NotNull Boolean labAiEnabled) {}

    @GetMapping
    @PreAuthorize("hasAnyAuthority('CLINIC_ADMIN','CLINIC_RESULT_INTERPRET')")
    @Operation(summary = "Is AI help with lab results switched on for this practice")
    public ResponseEntity<ApiResponse<ClinicAiSettingsService.Settings>> get() {
        return ResponseEntity.ok(ApiResponse.success(service.get(TenantContext.getTenantIdAsObject().getValue())));
    }

    @PutMapping
    @PreAuthorize("hasAuthority('CLINIC_ADMIN')")
    @Operation(summary = "Switch AI help with lab results on or off for this practice. Audited")
    public ResponseEntity<ApiResponse<ClinicAiSettingsService.Settings>> set(@Valid @RequestBody Request req) {
        return ResponseEntity.ok(ApiResponse.success("Saved", service.setLabAi(TenantContext.getTenantIdAsObject().getValue(), req.labAiEnabled(), TenantContext.getCurrentUserId())));
    }
}
