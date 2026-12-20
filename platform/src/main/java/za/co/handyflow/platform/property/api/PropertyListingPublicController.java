package za.co.handyflow.platform.property.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.property.application.internal.PropertyApplicationService;
import za.co.handyflow.platform.property.application.internal.PropertyApplicationService.PublicApply;
import za.co.handyflow.platform.property.application.internal.PropertyApplicationService.PublicListing;
import za.co.handyflow.platform.shared.ApiResponse;

import java.util.Map;

/** The public page behind a listing's apply link (PR-28). Under /api/v1/sign/, which is open to the public and rate limited. */
@RestController
@RequestMapping("/api/v1/sign/property-listing/{token}")
@RequiredArgsConstructor
@Tag(name = "Property listing (public link)")
public class PropertyListingPublicController {

    private final PropertyApplicationService service;

    @GetMapping
    public ResponseEntity<ApiResponse<PublicListing>> open(@PathVariable String token) {
        return ResponseEntity.ok(ApiResponse.success(service.publicListing(token)));
    }

    @PostMapping("/apply")
    public ResponseEntity<ApiResponse<Map<String, Boolean>>> apply(@PathVariable String token, @RequestBody PublicApply body) {
        service.apply(token, body);
        return ResponseEntity.ok(ApiResponse.success(Map.of("received", true)));
    }
}
