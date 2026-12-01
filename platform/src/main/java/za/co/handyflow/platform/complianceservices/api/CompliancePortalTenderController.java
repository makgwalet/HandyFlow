package za.co.handyflow.platform.complianceservices.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.complianceservices.application.internal.ClientTenderApprovalService;
import za.co.handyflow.platform.complianceservices.dto.PortalDtos.DecideTenderRequest;
import za.co.handyflow.platform.complianceservices.dto.PortalDtos.TenderView;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.HandyFlowException;

import java.util.List;
import java.util.UUID;

/** The client's side of tender approval: see the tenders being prepared for them, and, if they are the authorised representative, approve or reject. */
@RestController
@RequestMapping("/api/v1/compliance-services/portal/me/tenders")
@RequiredArgsConstructor
@Tag(name = "Compliance Services Client Portal - Tenders", description = "Approve or reject a tender the practice is preparing for the client")
public class CompliancePortalTenderController {

    private static final String PORTAL = "hasAuthority('PORTAL_USER')";

    private final ClientTenderApprovalService service;

    @GetMapping
    @PreAuthorize(PORTAL)
    public ResponseEntity<ApiResponse<List<TenderView>>> tenders(@RequestParam(required = false) UUID clientId) {
        return ResponseEntity.ok(ApiResponse.success(service.forPortal(userId(), clientId)));
    }

    @PostMapping("/{tenderId}/approve")
    @PreAuthorize(PORTAL)
    public ResponseEntity<ApiResponse<TenderView>> approve(@PathVariable UUID tenderId, @Valid @RequestBody(required = false) DecideTenderRequest request) {
        return ResponseEntity.ok(ApiResponse.success("Approved", service.decide(userId(), tenderId, true, request == null ? null : request.note())));
    }

    @PostMapping("/{tenderId}/reject")
    @PreAuthorize(PORTAL)
    public ResponseEntity<ApiResponse<TenderView>> reject(@PathVariable UUID tenderId, @Valid @RequestBody DecideTenderRequest request) {
        return ResponseEntity.ok(ApiResponse.success("Rejected", service.decide(userId(), tenderId, false, request.note())));
    }

    private UUID userId() {
        try {
            return UUID.fromString(SecurityContextHolder.getContext().getAuthentication().getName());
        } catch (Exception e) {
            throw new HandyFlowException("Invalid portal session", HttpStatus.UNAUTHORIZED, "INVALID_PORTAL_SESSION");
        }
    }
}
