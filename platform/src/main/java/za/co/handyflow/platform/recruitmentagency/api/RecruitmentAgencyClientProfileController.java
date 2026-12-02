package za.co.handyflow.platform.recruitmentagency.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.recruitmentagency.application.internal.RecruitmentAgencyClientProfileService;
import za.co.handyflow.platform.recruitmentagency.dto.ClientProfileDtos.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/recruitment-agency/clients/{clientId}")
@RequiredArgsConstructor
@Tag(name = "Recruitment Agency", description = "Client profile: details, contacts, history and scorecard")
public class RecruitmentAgencyClientProfileController {

    private static final String READ = "hasAnyAuthority('RECRUITMENTAGENCY_READ','RECRUITMENTAGENCY_MANAGE','RECRUITMENTAGENCY_ADMIN')";
    private static final String MANAGE = "hasAnyAuthority('RECRUITMENTAGENCY_MANAGE','RECRUITMENTAGENCY_ADMIN')";

    private final RecruitmentAgencyClientProfileService service;
    private final FeatureGuard featureGuard;

    @GetMapping("/profile")
    @PreAuthorize(READ)
    @Operation(summary = "The whole client page: details, contacts, scorecard and recent activity")
    public ResponseEntity<ApiResponse<ClientProfileResponse>> profile(@PathVariable UUID clientId) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success(service.profile(TenantContext.getTenantIdAsObject(), clientId)));
    }

    @PutMapping("/details")
    @PreAuthorize(MANAGE)
    @Operation(summary = "Update where the client is, what they do and who looks after them")
    public ResponseEntity<ApiResponse<Void>> updateDetails(@PathVariable UUID clientId,
                                                           @Valid @RequestBody UpdateClientDetailsRequest req) {
        featureGuard.requireModule("recruitmentagency");
        service.updateDetails(TenantContext.getTenantIdAsObject(), clientId, req);
        return ResponseEntity.ok(ApiResponse.success("Client details saved", null));
    }

    @GetMapping("/contacts")
    @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<List<ContactResponse>>> contacts(@PathVariable UUID clientId) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success(service.contacts(TenantContext.getTenantIdAsObject(), clientId)));
    }

    @PostMapping("/contacts")
    @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<ContactResponse>> addContact(@PathVariable UUID clientId,
                                                                   @Valid @RequestBody ContactRequest req) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Contact added",
                service.addContact(TenantContext.getTenantIdAsObject(), clientId, req)));
    }

    @PutMapping("/contacts/{contactId}")
    @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<ContactResponse>> updateContact(@PathVariable UUID clientId, @PathVariable UUID contactId,
                                                                      @Valid @RequestBody ContactRequest req) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success("Contact saved",
                service.updateContact(TenantContext.getTenantIdAsObject(), clientId, contactId, req)));
    }

    @DeleteMapping("/contacts/{contactId}")
    @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Void>> removeContact(@PathVariable UUID clientId, @PathVariable UUID contactId) {
        featureGuard.requireModule("recruitmentagency");
        service.removeContact(TenantContext.getTenantIdAsObject(), clientId, contactId);
        return ResponseEntity.ok(ApiResponse.success("Contact removed", null));
    }

    @GetMapping("/interactions")
    @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<List<InteractionResponse>>> interactions(@PathVariable UUID clientId) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success(service.interactions(TenantContext.getTenantIdAsObject(), clientId)));
    }

    @PostMapping("/interactions")
    @PreAuthorize(MANAGE)
    @Operation(summary = "Log a call, email, meeting or note with the client")
    public ResponseEntity<ApiResponse<InteractionResponse>> logInteraction(@PathVariable UUID clientId,
                                                                           @Valid @RequestBody InteractionRequest req) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Logged",
                service.logInteraction(TenantContext.getTenantIdAsObject(), clientId, req,
                        TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName())));
    }
}
