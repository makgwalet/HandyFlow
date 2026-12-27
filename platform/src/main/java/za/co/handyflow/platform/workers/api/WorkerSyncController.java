package za.co.handyflow.platform.workers.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.SyncHandler;
import za.co.handyflow.platform.shared.WorkerApps;
import za.co.handyflow.platform.shared.WorkerToken;
import za.co.handyflow.platform.workers.application.Sync;

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Work that was saved on a phone. The answer is 200 with a result for each item; anything else means that nothing was looked at and the phone keeps all of it. */
@RestController
@RequestMapping("/api/v1/sync/{app}")
@RequiredArgsConstructor
@Tag(name = "Field workers: sending", description = "Work done without signal")
public class WorkerSyncController {

    public record Batch(@NotNull(message = "Nothing was sent") @Size(min = 1, max = 100, message = "Send 1 to 100 items at a time") List<Sync.Item> items) {}
    public record Answer(List<Sync.Result> results, Instant receivedAt) {}

    private final Sync sync;
    private final WorkerApps apps;
    private final FeatureGuard featureGuard;
    private final ObjectMapper json;

    @PostMapping("/batches")
    @PreAuthorize("hasAnyAuthority('WORKER_APP', 'WORKER_SEND')")
    @Operation(summary = "Send 1 to 100 items, in the order in which they were done. Sending an item again is safe")
    public ResponseEntity<ApiResponse<Answer>> batch(@PathVariable String app, @Valid @RequestBody Batch b, @RequestAttribute(WorkerToken.ATTRIBUTE) WorkerToken token) {
        check(app, token);
        return ResponseEntity.ok(ApiResponse.success(new Answer(sync.batch(TenantContext.getTenantIdAsObject(), TenantContext.getCurrentUserId(), token, b.items()), Instant.now())));
    }

    @PostMapping(value = "/files", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAnyAuthority('WORKER_APP', 'WORKER_SEND')")
    @Operation(summary = "Send one photo or other file that belongs to an item sent before")
    public ResponseEntity<ApiResponse<Sync.Result>> file(@PathVariable String app, @RequestParam("file") MultipartFile file, @RequestParam("id") UUID id, @RequestParam("type") String type, @RequestParam("payload") String payload,
                                                         @RequestParam("capturedAt") Instant capturedAt, @RequestParam(value = "offset", required = false) String offset, @RequestAttribute(WorkerToken.ATTRIBUTE) WorkerToken token) {
        check(app, token);
        try {
            JsonNode p = json.readTree(payload);
            return ResponseEntity.ok(ApiResponse.success(sync.file(TenantContext.getTenantIdAsObject(), TenantContext.getCurrentUserId(), token, new Sync.Item(id, type, p, capturedAt, offset),
                    new SyncHandler.File(file.getOriginalFilename(), file.getContentType(), file.getBytes()))));
        } catch (IOException e) { throw new IllegalArgumentException("The file could not be read."); }
    }

    /** The filter has compared the address with the token already; this holds when somebody writes the address in another way. A company that may not change things gets 402, and the phones keep everything. */
    private void check(String app, WorkerToken token) {
        if (!token.app().equals(app)) throw new HandyFlowException("This sign-in is for another app.", HttpStatus.FORBIDDEN, "WRONG_AUDIENCE");
        featureGuard.requireModule(apps.find(app).orElseThrow().moduleKey());
    }
}
