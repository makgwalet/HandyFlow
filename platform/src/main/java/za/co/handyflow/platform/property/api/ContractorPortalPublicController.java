package za.co.handyflow.platform.property.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.property.application.internal.ContractorPortalService;
import za.co.handyflow.platform.property.application.internal.ContractorPortalService.ClaimRequest;
import za.co.handyflow.platform.property.application.internal.ContractorPortalService.View;
import za.co.handyflow.platform.property.application.internal.PropertyMaintenanceJobService.QuoteRequest;
import za.co.handyflow.platform.shared.ApiResponse;

/** The contractor's job page (PR-30). Under /api/v1/sign/, which is open to the public and rate limited. The random link is the key; only its hash is stored. */
@RestController
@RequestMapping("/api/v1/sign/property-job/{token}")
@RequiredArgsConstructor
@Tag(name = "Property contractor job (public link)")
public class ContractorPortalPublicController {

    private final ContractorPortalService service;

    public record DeclineRequest(String reason) {}

    @GetMapping
    public ResponseEntity<ApiResponse<View>> open(@PathVariable String token, HttpServletRequest req) {
        return ResponseEntity.ok(ApiResponse.success(service.open(token, req.getRemoteAddr())));
    }

    @PostMapping("/quote")
    public ResponseEntity<ApiResponse<View>> quote(@PathVariable String token, @RequestBody QuoteRequest q, HttpServletRequest req) {
        return ResponseEntity.ok(ApiResponse.success(service.quote(token, q, req.getRemoteAddr())));
    }

    @PostMapping("/decline")
    public ResponseEntity<ApiResponse<View>> decline(@PathVariable String token, @RequestBody DeclineRequest d, HttpServletRequest req) {
        return ResponseEntity.ok(ApiResponse.success(service.decline(token, d.reason(), req.getRemoteAddr())));
    }

    @PostMapping("/claim")
    public ResponseEntity<ApiResponse<View>> claim(@PathVariable String token, @RequestBody ClaimRequest c, HttpServletRequest req) {
        return ResponseEntity.ok(ApiResponse.success(service.claim(token, c, req.getRemoteAddr())));
    }
}
