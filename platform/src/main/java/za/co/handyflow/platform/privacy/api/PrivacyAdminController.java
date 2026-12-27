package za.co.handyflow.platform.privacy.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import za.co.handyflow.platform.privacy.application.Breaches;
import za.co.handyflow.platform.privacy.application.Retention;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.HandyFlowException;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin/privacy")
@RequiredArgsConstructor
@Tag(name = "Admin - Breaches and retention", description = "The breach register and the retention schedule")
public class PrivacyAdminController {

    public record Step(String step, Instant doneAt, String note, String reference, boolean notNeeded) {}
    public record Slug(String slug) {}
    public record Message(String message) {}
    public record RuleChange(int months, String confirmedBy, boolean on) {}
    public record Decision(boolean yes) {}

    private final Breaches breaches;
    private final Retention retention;

    @GetMapping("/breaches")
    @PreAuthorize("hasAnyAuthority('ADMIN_BREACH_MANAGE', 'ADMIN_AUDIT_READ')")
    @Operation(summary = "The breach register, open ones first")
    public ResponseEntity<ApiResponse<List<Breaches.Breach>>> breaches() { return ok(breaches.all()); }

    @PostMapping("/breaches")
    @PreAuthorize("hasAuthority('ADMIN_BREACH_MANAGE')")
    @Operation(summary = "Add a breach")
    public ResponseEntity<ApiResponse<Breaches.Breach>> add(@RequestBody Breaches.New body, Authentication me) { return ok(breaches.add(id(me), email(me), body)); }

    @PostMapping("/breaches/{id}/steps")
    @PreAuthorize("hasAuthority('ADMIN_BREACH_MANAGE')")
    @Operation(summary = "Write down a step: CONTAINED, ASSESSED, CUSTOMERS_TOLD, REGULATOR_TOLD, PEOPLE_TOLD, LEARNED; or say why it is not needed")
    public ResponseEntity<ApiResponse<Breaches.Breach>> step(@PathVariable UUID id, @RequestBody Step b, Authentication me) { return ok(breaches.step(id(me), email(me), id, b.step(), b.doneAt(), b.note(), b.reference(), b.notNeeded())); }

    @PostMapping("/breaches/{id}/companies")
    @PreAuthorize("hasAuthority('ADMIN_BREACH_MANAGE')")
    @Operation(summary = "Add a company whose data is affected")
    public ResponseEntity<ApiResponse<Breaches.Breach>> company(@PathVariable UUID id, @RequestBody Slug b, Authentication me) { return ok(breaches.addCompany(id(me), email(me), id, b.slug())); }

    @PostMapping("/breaches/{id}/companies/{tenantId}/tell")
    @PreAuthorize("hasAuthority('ADMIN_BREACH_MANAGE')")
    @Operation(summary = "Email the owners of an affected company, and show it on their privacy page")
    public ResponseEntity<ApiResponse<Breaches.Breach>> tell(@PathVariable UUID id, @PathVariable UUID tenantId, @RequestBody Message b, Authentication me) { return ok(breaches.tellCompany(id(me), email(me), id, tenantId, b.message())); }

    @PostMapping("/breaches/{id}/close")
    @PreAuthorize("hasAuthority('ADMIN_BREACH_MANAGE')")
    @Operation(summary = "Close it, once every step is done or explained")
    public ResponseEntity<ApiResponse<Breaches.Breach>> close(@PathVariable UUID id, Authentication me) { return ok(breaches.close(id(me), email(me), id)); }

    @GetMapping("/retention/rules")
    @PreAuthorize("hasAnyAuthority('ADMIN_RETENTION_MANAGE', 'ADMIN_AUDIT_READ')")
    @Operation(summary = "The retention schedule")
    public ResponseEntity<ApiResponse<List<Retention.Rule>>> rules() { return ok(retention.rules()); }

    @PutMapping("/retention/rules/{key}")
    @PreAuthorize("hasAuthority('ADMIN_RETENTION_MANAGE')")
    @Operation(summary = "Change a period, write down who confirmed it, and switch the rule on or back to a dry run")
    public ResponseEntity<ApiResponse<Retention.Rule>> change(@PathVariable String key, @RequestBody RuleChange b, Authentication me) { return ok(retention.change(id(me), email(me), key, b.months(), b.confirmedBy(), b.on())); }

    @GetMapping("/retention/runs")
    @PreAuthorize("hasAnyAuthority('ADMIN_RETENTION_MANAGE', 'ADMIN_AUDIT_READ')")
    @Operation(summary = "Dry runs, and real runs with their certificates")
    public ResponseEntity<ApiResponse<List<Retention.Run>>> runs() { return ok(retention.runs()); }

    @PostMapping("/retention/dry-runs")
    @PreAuthorize("hasAuthority('ADMIN_RETENTION_MANAGE')")
    @Operation(summary = "Count what would be removed. Changes nothing")
    public ResponseEntity<ApiResponse<Retention.Run>> dryRun(Authentication me) { return ok(retention.dryRun(id(me), email(me))); }

    @PostMapping("/retention/runs")
    @PreAuthorize("hasAuthority('ADMIN_RETENTION_MANAGE')")
    @Operation(summary = "Ask for a real run of the rules that are on. Someone else must approve it")
    public ResponseEntity<ApiResponse<Retention.Run>> ask(Authentication me) { return ok(retention.ask(id(me), email(me))); }

    @PostMapping("/retention/runs/{id}/decision")
    @PreAuthorize("hasAuthority('ADMIN_RETENTION_MANAGE')")
    @Operation(summary = "Approve a run that someone else asked for, or refuse it")
    public ResponseEntity<ApiResponse<Retention.Run>> decide(@PathVariable UUID id, @RequestBody Decision b, Authentication me) { return ok(retention.decide(id(me), email(me), id, b.yes())); }

    /** As AdminJwtFilter puts it there: the id as the principal, the email in the details. */
    private static UUID id(Authentication a) {
        try { return UUID.fromString(String.valueOf(a.getPrincipal())); } catch (IllegalArgumentException e) { throw new HandyFlowException("No admin context", HttpStatus.UNAUTHORIZED, "NO_CONTEXT"); }
    }

    private static String email(Authentication a) { return a.getDetails() instanceof Map<?, ?> m && m.get("email") != null && !m.get("email").toString().isBlank() ? m.get("email").toString() : "unknown-admin"; }

    private static <T> ResponseEntity<ApiResponse<T>> ok(T data) { return ResponseEntity.ok(ApiResponse.success(data)); }
}
