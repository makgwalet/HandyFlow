package za.co.handyflow.platform.settings.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import za.co.handyflow.platform.settings.application.SettingsService;
import za.co.handyflow.platform.settings.application.SettingsService.Definitions;
import za.co.handyflow.platform.settings.application.SettingsService.Past;
import za.co.handyflow.platform.settings.application.SettingsService.Refused;
import za.co.handyflow.platform.settings.application.SettingsService.Save;
import za.co.handyflow.platform.settings.application.SettingsService.Values;
import za.co.handyflow.platform.settings.application.SettingsService.Who;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Settings of the company, its branches and its applications. Any signed-in person may ask: every setting has its own rights, and {@link SettingsService} leaves out what this
 * person may not see and refuses what they may not change. Somebody without any of them gets empty lists.
 */
@RestController
@RequestMapping("/api/v1/settings")
@PreAuthorize("isAuthenticated()")
@RequiredArgsConstructor
@Tag(name = "Settings", description = "All settings of the company, with where a value comes from and its history")
public class SettingsController {

    private final SettingsService settings;

    @GetMapping("/definitions")
    @Operation(summary = "The settings this person may see, of the applications the company has, and the branches they may choose")
    public ResponseEntity<ApiResponse<Definitions>> definitions() { return fresh(ApiResponse.success(settings.definitions(who()))); }

    @GetMapping("/values")
    @Operation(summary = "The values at a place: COMPANY, ENTITY:{id} or UNIT:{id}. For a branch only what a branch can have")
    public ResponseEntity<ApiResponse<Values>> values(@RequestParam(required = false) String scope) { return fresh(ApiResponse.success(settings.values(who(), scope))); }

    @PutMapping("/values")
    @Operation(summary = "Change, reset or restore settings at a place, now or from a day on. All or none; 409 VERSION_CONFLICT has the values as they are now")
    public ResponseEntity<ApiResponse<Values>> save(@RequestParam(required = false) String scope, @RequestBody Save body) {
        settings.save(who(), scope, body);
        return fresh(ApiResponse.success("Settings saved", settings.values(who(), scope)));
    }

    @GetMapping("/history/{key}")
    @Operation(summary = "Who changed a setting at a place, when, from what to what, and why")
    public ResponseEntity<ApiResponse<List<Past>>> history(@PathVariable String key, @RequestParam(required = false) String scope) {
        return fresh(ApiResponse.success(settings.history(who(), key, scope)));
    }

    @DeleteMapping("/booked/{id}")
    @Operation(summary = "Cancel a change that has not started yet")
    public ResponseEntity<ApiResponse<Void>> cancel(@PathVariable UUID id) {
        settings.cancel(who(), id);
        return fresh(ApiResponse.success("The change was cancelled", null));
    }

    @ExceptionHandler(Refused.class)
    public ResponseEntity<ApiResponse<Object>> refused(Refused e) { return ResponseEntity.status(e.status).body(new ApiResponse<>(false, e.getMessage(), e.data, e.code)); }

    /** A support session has no person; it can only look. */
    private static Who who() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        return new Who(TenantContext.getTenantIdAsObject(), TenantContext.isImpersonation() ? null : TenantContext.getCurrentUserId(), auth.getAuthorities().stream().map(GrantedAuthority::getAuthority).collect(Collectors.toSet()));
    }

    private static <T> ResponseEntity<ApiResponse<T>> fresh(ApiResponse<T> body) { return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body); }
}
