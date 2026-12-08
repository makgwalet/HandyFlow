package za.co.handyflow.platform.fleet.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.fleet.application.internal.LogbookIssueService;
import za.co.handyflow.platform.fleet.dto.IssueLogbookRequest;
import za.co.handyflow.platform.fleet.dto.LogbookIssueResponse;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.UserContext;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

@Tag(name = "Fleet - Issued logbooks")
@RestController
@RequestMapping("/api/v1/fleet/vehicles/{vehicleId}/logbook-issues")
@RequiredArgsConstructor
public class LogbookIssueController {

    private final LogbookIssueService issueService;
    private final FeatureGuard featureGuard;

    @PostMapping
    @PreAuthorize("hasAnyAuthority('FLEET_MANAGE','FLEET_TRIP_RECORD')")
    @Operation(summary = "Issue a SARS logbook: the PDF is stored as handed over and listed against the vehicle")
    public ResponseEntity<ApiResponse<LogbookIssueResponse>> issue(@PathVariable UUID vehicleId, @RequestBody IssueLogbookRequest request) {
        featureGuard.requireModule("fleet");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Logbook issued",
                issueService.issue(TenantContext.getTenantIdAsObject(), vehicleId, UserContext.getCurrentUserId(), request)));
    }

    @GetMapping
    @PreAuthorize("hasAuthority('FLEET_READ')")
    @Operation(summary = "Logbooks issued for this vehicle, newest first")
    public ResponseEntity<ApiResponse<List<LogbookIssueResponse>>> list(@PathVariable UUID vehicleId) {
        featureGuard.requireModule("fleet");
        return ResponseEntity.ok(ApiResponse.success(issueService.list(TenantContext.getTenantIdAsObject(), vehicleId)));
    }

    @GetMapping("/{issueId}/download")
    @PreAuthorize("hasAuthority('FLEET_READ')")
    @Operation(summary = "The issued logbook exactly as it was handed over (not redrawn from today's trips)")
    public ResponseEntity<byte[]> download(@PathVariable UUID vehicleId, @PathVariable UUID issueId) {
        featureGuard.requireModule("fleet");
        LogbookIssueService.Stored s = issueService.download(TenantContext.getTenantIdAsObject(), vehicleId, issueId);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(s.fileName(), StandardCharsets.UTF_8).build().toString())
                .contentType(MediaType.APPLICATION_PDF)
                .body(s.pdf());
    }
}
