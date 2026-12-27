package za.co.handyflow.platform.privacy.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import za.co.handyflow.platform.admin.SupportAccessFacade.Visit;
import za.co.handyflow.platform.privacy.application.AiControls;
import za.co.handyflow.platform.privacy.application.Breaches;
import za.co.handyflow.platform.privacy.application.Closures;
import za.co.handyflow.platform.privacy.application.CompanyExports;
import za.co.handyflow.platform.privacy.application.Me;
import za.co.handyflow.platform.privacy.application.SupportChoices;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.ListPage;
import za.co.handyflow.platform.shared.ListRequest;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** The company's page "Privacy and data". The company is always the one of the sign-in. Changes need PRIVACY_MANAGE, which owners hold; whoever may read the access log may read the log here. */
@RestController
@RequestMapping("/api/v1/privacy")
@RequiredArgsConstructor
@Tag(name = "Privacy and data", description = "What HandyFlow staff looked at, export of everything, closing the company, AI and security notices")
public class DataRightsController {

    public record Allow(int hours) {}
    public record Switch(boolean on) {}
    public record Closing(String companyName, String reason) {}
    public record Link(String path) {}

    private final SupportChoices support;
    private final CompanyExports exports;
    private final Closures closures;
    private final AiControls ai;
    private final Breaches breaches;

    // ── HandyFlow staff ─────────────────────────────────────────────────────────────────────────────────────────────

    @GetMapping("/support-access")
    @PreAuthorize("hasAnyAuthority('PRIVACY_MANAGE', 'AUDIT_READ')")
    @Operation(summary = "Every time HandyFlow staff opened your company: who, why, and each address they looked at. Fifty at a time: for older ones, give the start of the last one as before")
    public ResponseEntity<ApiResponse<List<Visit>>> visits(@RequestParam(required = false) Instant before) { return ok(support.visits(tenant(), before)); }

    @PostMapping("/support-access/{id}/end")
    @PreAuthorize("hasAuthority('PRIVACY_MANAGE')")
    @Operation(summary = "End a session that is open")
    public ResponseEntity<ApiResponse<List<Visit>>> end(@PathVariable UUID id) { support.end(tenant(), me(), id); return ok(support.visits(tenant(), null)); }

    @GetMapping("/support-visibility")
    @PreAuthorize("hasAnyAuthority('PRIVACY_MANAGE', 'AUDIT_READ')")
    @Operation(summary = "Which hidden kinds of data support may see now, and what was allowed before")
    public ResponseEntity<ApiResponse<List<SupportChoices.Allowed>>> allowed() { return ok(support.allowed(tenant())); }

    @PutMapping("/support-visibility/{shows}")
    @PreAuthorize("hasAuthority('PRIVACY_MANAGE')")
    @Operation(summary = "Let support see HEALTH, PAYROLL or IDENTITY for 1 hour to 7 days")
    public ResponseEntity<ApiResponse<List<SupportChoices.Allowed>>> allow(@PathVariable String shows, @RequestBody Allow body) { return ok(support.allow(tenant(), me(), shows, body.hours())); }

    @DeleteMapping("/support-visibility/{shows}")
    @PreAuthorize("hasAuthority('PRIVACY_MANAGE')")
    @Operation(summary = "Hide it again")
    public ResponseEntity<ApiResponse<List<SupportChoices.Allowed>>> hide(@PathVariable String shows) { return ok(support.stop(tenant(), me(), shows)); }

    // ── Export ──────────────────────────────────────────────────────────────────────────────────────────────────────

    @GetMapping("/exports")
    @PreAuthorize("hasAuthority('PRIVACY_MANAGE')")
    @Operation(summary = "The exports of the company")
    public ResponseEntity<ApiResponse<List<CompanyExports.Export>>> exports() { return ok(exports.list(tenant())); }

    @GetMapping("/exports/{id}")
    @PreAuthorize("hasAuthority('PRIVACY_MANAGE')")
    @Operation(summary = "One export, with the list of every table and why some are left out")
    public ResponseEntity<ApiResponse<CompanyExports.Export>> export(@PathVariable UUID id) { return ok(exports.one(tenant(), id)); }

    @PostMapping("/exports")
    @PreAuthorize("hasAuthority('PRIVACY_MANAGE')")
    @Operation(summary = "Make a copy of all data in the background: CSV and JSON for every module, and all files. Every owner is told")
    public ResponseEntity<ApiResponse<CompanyExports.Export>> ask() { return ok(exports.ask(tenant(), me())); }

    @PostMapping("/exports/{id}/link")
    @PreAuthorize("hasAuthority('PRIVACY_MANAGE')")
    @Operation(summary = "A download link that works for five minutes")
    public ResponseEntity<ApiResponse<Link>> link(@PathVariable UUID id) { return ok(new Link(exports.link(tenant(), id, me()))); }

    // ── Closing ─────────────────────────────────────────────────────────────────────────────────────────────────────

    @GetMapping("/closure")
    @PreAuthorize("hasAuthority('PRIVACY_MANAGE')")
    @Operation(summary = "The request to close the company: the open one, or the last one")
    public ResponseEntity<ApiResponse<Closures.Closure>> closure() { return ok(closures.current(tenant(), TenantContext.getCurrentUserId()).orElse(null)); }

    @PostMapping("/closure")
    @PreAuthorize("hasAuthority('PRIVACY_MANAGE')")
    @Operation(summary = "An owner asks to close the company. Needs its name, typed")
    public ResponseEntity<ApiResponse<Closures.Closure>> askToClose(@RequestBody Closing body) { return ok(closures.ask(tenant(), me(), body.companyName(), body.reason())); }

    @PostMapping("/closure/confirm")
    @PreAuthorize("hasAuthority('PRIVACY_MANAGE')")
    @Operation(summary = "A second person confirms. The company closes 30 days later")
    public ResponseEntity<ApiResponse<Closures.Closure>> confirmClosing(@RequestBody Closing body) { return ok(closures.confirm(tenant(), me(), body.companyName())); }

    @DeleteMapping("/closure")
    @PreAuthorize("hasAuthority('PRIVACY_MANAGE')")
    @Operation(summary = "Stop it, at any time in the 30 days")
    public ResponseEntity<ApiResponse<Closures.Closure>> stopClosing() { return ok(closures.cancel(tenant(), me())); }

    // ── AI ──────────────────────────────────────────────────────────────────────────────────────────────────────────

    @GetMapping("/ai")
    @PreAuthorize("hasAnyAuthority('PRIVACY_MANAGE', 'AUDIT_READ')")
    @Operation(summary = "Every AI feature: what it is for, what it sends, to whom, in which country, and whether it is on")
    public ResponseEntity<ApiResponse<List<AiControls.Feature>>> ai() { return ok(ai.features(TenantContext.getTenantIdAsObject())); }

    @PutMapping("/ai/{feature}")
    @PreAuthorize("hasAuthority('PRIVACY_MANAGE')")
    @Operation(summary = "Switch an AI feature on or off. All are off to begin with")
    public ResponseEntity<ApiResponse<List<AiControls.Feature>>> switchAi(@PathVariable String feature, @RequestBody Switch body) {
        TenantId t = TenantContext.getTenantIdAsObject();
        Me me = me();
        ai.turn(t, feature, body.on(), me.id(), me.name());
        return ok(ai.features(t));
    }

    @GetMapping("/ai/calls")
    @PreAuthorize("hasAnyAuthority('PRIVACY_MANAGE', 'AUDIT_READ')")
    @Operation(summary = "Who asked AI, about which record, which model and when. Never the question or the answer")
    public ResponseEntity<ApiResponse<ListPage<AiControls.Call>>> calls(ListRequest ask) { return ok(ai.calls(TenantContext.getTenantIdAsObject(), ask)); }

    // ── Security notices ────────────────────────────────────────────────────────────────────────────────────────────

    @GetMapping("/notices")
    @PreAuthorize("hasAnyAuthority('PRIVACY_MANAGE', 'AUDIT_READ')")
    @Operation(summary = "Security incidents that affected your data, as HandyFlow told you")
    public ResponseEntity<ApiResponse<List<Breaches.Notice>>> notices() { return ok(breaches.notices(tenant())); }

    private static UUID tenant() { return TenantContext.getTenantIdAsObject().getValue(); }

    private static Me me() { return new Me(TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName()); }

    private static <T> ResponseEntity<ApiResponse<T>> ok(T data) { return ResponseEntity.ok(ApiResponse.success(data)); }
}
