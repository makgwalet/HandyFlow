package za.co.handyflow.platform.measures.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.measures.api.MeasureViews.Home;
import za.co.handyflow.platform.measures.application.HomePages;
import za.co.handyflow.platform.measures.application.MeasureDesk;
import za.co.handyflow.platform.measures.application.Viewer;
import za.co.handyflow.platform.shared.ApiResponse;

import java.util.List;
import java.util.UUID;

/** The home page. Everybody has one; what is on it follows from the rights, so there is no right to ask for here. */
@RestController
@RequestMapping("/api/v1/home")
@RequiredArgsConstructor
@Tag(name = "Home", description = "The home page by role, rearranged by each person")
public class HomeController {

    public record Tiles(List<String> tiles) {}

    private final MeasureDesk desk;
    private final HomePages pages;

    @GetMapping
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "At most six figures for this person. period is a name such as THIS_MONTH; unit is a branch or another unit of the organisation")
    public ResponseEntity<ApiResponse<Home>> home(@RequestParam(required = false) String period, @RequestParam(required = false) UUID unit) {
        MeasureDesk.Page p = desk.home(Viewer.signedIn(), period, unit);
        return ok(new Home(p.layout().from(), p.layout().roles(), p.period().name(), unit == null ? null : unit.toString(), p.today(), p.figures(), p.available().stream().map(m -> MeasureController.definition(m)).toList(), p.units(), MeasureController.periods()));
    }

    @PutMapping("/layout")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "My own order: the keys of at most six measures")
    public ResponseEntity<ApiResponse<Home>> save(@RequestBody Tiles body) { pages.save(Viewer.signedIn(), body.tiles()); return home(null, null); }

    @DeleteMapping("/layout")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Back to what is set for my role")
    public ResponseEntity<ApiResponse<Home>> forget() { pages.forget(Viewer.signedIn()); return home(null, null); }

    @GetMapping("/roles")
    @PreAuthorize("hasAuthority('SETTINGS_MANAGE')")
    @Operation(summary = "Every role, its default home page, and the measures that it may show")
    public ResponseEntity<ApiResponse<List<HomePages.RoleLayout>>> roles() { return ok(pages.roles(Viewer.signedIn())); }

    @PutMapping("/roles/{roleId}")
    @PreAuthorize("hasAuthority('SETTINGS_MANAGE')")
    @Operation(summary = "Set the default home page of a role. People who arranged their own page keep it")
    public ResponseEntity<ApiResponse<List<HomePages.RoleLayout>>> saveRole(@PathVariable UUID roleId, @RequestBody Tiles body) { pages.saveRole(Viewer.signedIn(), roleId, body.tiles()); return roles(); }

    @DeleteMapping("/roles/{roleId}")
    @PreAuthorize("hasAuthority('SETTINGS_MANAGE')")
    @Operation(summary = "Remove the default of a role")
    public ResponseEntity<ApiResponse<List<HomePages.RoleLayout>>> forgetRole(@PathVariable UUID roleId) { pages.forgetRole(Viewer.signedIn(), roleId); return roles(); }

    private static <T> ResponseEntity<ApiResponse<T>> ok(T data) { return ResponseEntity.ok(ApiResponse.success("OK", data)); }
}
