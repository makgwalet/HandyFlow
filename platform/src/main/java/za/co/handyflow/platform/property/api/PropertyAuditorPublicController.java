package za.co.handyflow.platform.property.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.property.application.internal.PropertyAgencyService;
import za.co.handyflow.platform.property.application.internal.PropertyAgencyService.Pack;
import za.co.handyflow.platform.shared.ApiResponse;

/** The auditor's read-only page (PR-31). Under /api/v1/sign/, open to the public and rate limited. The random link is the key; only its hash is stored; every visit is logged. */
@RestController
@RequestMapping("/api/v1/sign/property-audit/{token}")
@RequiredArgsConstructor
@Tag(name = "Property trust audit (public link)")
public class PropertyAuditorPublicController {

    private final PropertyAgencyService service;

    @GetMapping
    public ResponseEntity<ApiResponse<Pack>> open(@PathVariable String token, HttpServletRequest req) {
        return ResponseEntity.ok(ApiResponse.success(service.openAsAuditor(token, req.getRemoteAddr())));
    }
}
