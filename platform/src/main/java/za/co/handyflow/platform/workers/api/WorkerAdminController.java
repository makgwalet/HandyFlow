package za.co.handyflow.platform.workers.api;

import za.co.handyflow.platform.shared.ListRequest;
import za.co.handyflow.platform.shared.ListPage;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.workers.application.Sync;
import za.co.handyflow.platform.workers.application.Workers;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** For the supervisor, on the web. The end of a worker's access is the end of a membership: POST /people/{id}/end. */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
@Tag(name = "Field workers", description = "Workers, their phones and what phones could not send")
public class WorkerAdminController {

    public record AddBody(@NotNull(message = "Choose an employee") UUID employeeId, @NotBlank(message = "Choose an app") String app, @Size(max = 30) String staffNo, @Size(max = 30) String phone, @Size(max = 200) List<UUID> unitIds, Instant endsAt) {}
    public record AppBody(@NotBlank(message = "Choose an app") String app, @Size(max = 200) List<UUID> unitIds) {}
    public record SharedBody(@NotBlank(message = "Choose an app") String app, @NotBlank(message = "Give the phone a name") @Size(max = 100) String name) {}
    public record ReasonBody(@NotBlank(message = "Say why") @Size(max = 300) String reason) {}
    public record SettingsBody(int offlineHours) {}
    public record SettleBody(boolean again, @NotBlank(message = "Say why") @Size(max = 300) String note) {}
    public record Options(List<Workers.AppName> apps, List<Workers.Candidate> employees) {}

    private final Workers workers;
    private final Sync sync;

    @GetMapping("/workers")
    @PreAuthorize("hasAnyAuthority('WORKER_MANAGE', 'DEVICE_MANAGE')")
    public ResponseEntity<ApiResponse<List<Workers.Worker>>> list() { return ok(workers.list(tenant())); }

    @GetMapping("/workers/page")
    @PreAuthorize("hasAnyAuthority('WORKER_MANAGE', 'DEVICE_MANAGE')")
    @Operation(summary = "One page of the list /workers", description = "?q=&sort=&size=50&cursor=&total=true")
    public ResponseEntity<ApiResponse<ListPage<Workers.Worker>>> page(ListRequest ask) {
        return ResponseEntity.ok(ApiResponse.success(workers.page(tenant(), ask)));
    }

    @GetMapping("/workers/options")
    @PreAuthorize("hasAuthority('WORKER_MANAGE')")
    @Operation(summary = "The apps, and the employees who are not workers yet")
    public ResponseEntity<ApiResponse<Options>> options() { return ok(new Options(workers.apps(), workers.candidates(tenant()))); }

    @PostMapping("/workers")
    @PreAuthorize("hasAuthority('WORKER_MANAGE')")
    @Operation(summary = "Add a worker. The first PIN and the code for the phone are shown once")
    public ResponseEntity<ApiResponse<Workers.Handover>> add(@Valid @RequestBody AddBody b) { return secret(HttpStatus.CREATED, workers.add(tenant(), me(), new Workers.Add(b.employeeId(), b.app(), b.staffNo(), b.phone(), b.unitIds(), b.endsAt()))); }

    @PostMapping("/workers/{id}/apps")
    @PreAuthorize("hasAuthority('WORKER_MANAGE')")
    @Operation(summary = "Give a worker another app")
    public ResponseEntity<ApiResponse<Workers.Code>> addApp(@PathVariable UUID id, @Valid @RequestBody AppBody b) { return secret(HttpStatus.CREATED, workers.addApp(tenant(), me(), id, b.app(), b.unitIds())); }

    @PostMapping("/workers/{id}/apps/{app}/take-away")
    @PreAuthorize("hasAuthority('WORKER_MANAGE')")
    @Operation(summary = "Take an app away. Work that is still on the phone is not accepted any more")
    public ResponseEntity<ApiResponse<Void>> removeApp(@PathVariable UUID id, @PathVariable String app, @Valid @RequestBody ReasonBody b) { workers.removeApp(tenant(), me(), id, app, b.reason()); return ok(null); }

    @PostMapping("/workers/{id}/pin-reset")
    @PreAuthorize("hasAuthority('WORKER_MANAGE')")
    @Operation(summary = "A new first PIN, shown once")
    public ResponseEntity<ApiResponse<Map<String, String>>> resetPin(@PathVariable UUID id) { return secret(HttpStatus.OK, Map.of("pin", workers.resetPin(tenant(), me(), id))); }

    @PostMapping("/workers/{id}/codes")
    @PreAuthorize("hasAuthority('DEVICE_MANAGE')")
    @Operation(summary = "A one-time code for another phone of this worker. Valid for 15 minutes")
    public ResponseEntity<ApiResponse<Workers.Code>> code(@PathVariable UUID id, @Valid @RequestBody AppBody b) { return secret(HttpStatus.CREATED, workers.codeFor(tenant(), me(), id, b.app())); }

    @GetMapping("/devices")
    @PreAuthorize("hasAuthority('DEVICE_MANAGE')")
    public ResponseEntity<ApiResponse<List<Workers.Device>>> devices() { return ok(workers.devices(tenant())); }

    @PostMapping("/devices/codes")
    @PreAuthorize("hasAuthority('DEVICE_MANAGE')")
    @Operation(summary = "A one-time code for a phone that several people use")
    public ResponseEntity<ApiResponse<Workers.Code>> sharedCode(@Valid @RequestBody SharedBody b) { return secret(HttpStatus.CREATED, workers.codeForShared(tenant(), me(), b.app(), b.name())); }

    @DeleteMapping("/devices/{id}")
    @PreAuthorize("hasAuthority('DEVICE_MANAGE')")
    @Operation(summary = "Block a phone that was lost or stolen. The app empties itself the next time it runs with signal")
    public ResponseEntity<ApiResponse<Void>> revoke(@PathVariable UUID id, @Valid @RequestBody ReasonBody b) { workers.revoke(tenant(), me(), id, b.reason()); return ok(null); }

    @GetMapping("/workers/settings")
    @PreAuthorize("hasAnyAuthority('WORKER_MANAGE', 'DEVICE_MANAGE')")
    public ResponseEntity<ApiResponse<Workers.Settings>> settings() { return ok(workers.settings(tenant())); }

    @PutMapping("/workers/settings")
    @PreAuthorize("hasAuthority('DEVICE_MANAGE')")
    @Operation(summary = "How many hours a phone may be used without contact, 1 to 72")
    public ResponseEntity<ApiResponse<Workers.Settings>> save(@RequestBody SettingsBody b) { return ok(workers.saveSettings(tenant(), me(), b.offlineHours())); }

    @GetMapping("/workers/reviews")
    @PreAuthorize("hasAuthority('WORKER_MANAGE')")
    @Operation(summary = "Work from phones that somebody has to decide about")
    public ResponseEntity<ApiResponse<List<Sync.Waiting>>> reviews() { return ok(sync.waiting(tenant())); }

    @PostMapping("/workers/reviews/{app}/{id}")
    @PreAuthorize("hasAuthority('WORKER_MANAGE')")
    @Operation(summary = "again: put it into the application now. Otherwise close it, with a note")
    public ResponseEntity<ApiResponse<Sync.Result>> settle(@PathVariable String app, @PathVariable UUID id, @Valid @RequestBody SettleBody b) { return ok(sync.settle(tenant(), me(), app, id, b.again(), b.note())); }

    private static TenantId tenant() { return TenantContext.getTenantIdAsObject(); }
    private static UUID me() { return TenantContext.getCurrentUserId(); }
    private static <T> ResponseEntity<ApiResponse<T>> ok(T data) { return ResponseEntity.ok(ApiResponse.success(data)); }
    private static <T> ResponseEntity<ApiResponse<T>> secret(HttpStatus status, T data) { return ResponseEntity.status(status).cacheControl(CacheControl.noStore()).body(ApiResponse.success(data)); }
}
