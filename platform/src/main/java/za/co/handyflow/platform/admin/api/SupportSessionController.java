package za.co.handyflow.platform.admin.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import za.co.handyflow.platform.admin.SupportAccessFacade.Look;
import za.co.handyflow.platform.admin.application.internal.SupportSessions;
import za.co.handyflow.platform.admin.application.internal.SupportSessions.Session;
import za.co.handyflow.platform.shared.ApiResponse;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin/support-sessions")
@RequiredArgsConstructor
@Tag(name = "Admin - Support sessions", description = "Looking into a customer's company, with a ticket, and in an emergency with two people")
public class SupportSessionController {

    public record Text(String text) {}
    public record Detail(Session session, List<Look> looks) {}
    public record Link(String url) {}

    private final SupportSessions sessions;

    @GetMapping
    @PreAuthorize("hasAnyAuthority('ADMIN_TENANT_IMPERSONATE', 'ADMIN_EMERGENCY_APPROVE', 'ADMIN_AUDIT_READ')")
    @Operation(summary = "The latest sessions. Support staff see their own and what waits for a decision; auditors see all")
    public ResponseEntity<ApiResponse<List<Session>>> list(@RequestParam(required = false) String tenant, Authentication me) {
        boolean all = me.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ADMIN_AUDIT_READ"));
        return ok(sessions.latest(tenant, all ? null : StaffPrincipal.of(me).id()));
    }

    @GetMapping("/modules")
    @PreAuthorize("hasAuthority('ADMIN_TENANT_IMPERSONATE')")
    @Operation(summary = "The parts of HandyFlow a session can name")
    public ResponseEntity<ApiResponse<List<String>>> modules() { return ok(sessions.allModules()); }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('ADMIN_EMERGENCY_APPROVE', 'ADMIN_AUDIT_READ')")
    @Operation(summary = "One session with every address that was opened in it")
    public ResponseEntity<ApiResponse<Detail>> one(@PathVariable UUID id) { return ok(new Detail(sessions.one(id), sessions.looks(id))); }

    @PostMapping
    @PreAuthorize("hasAuthority('ADMIN_TENANT_IMPERSONATE')")
    @Operation(summary = "Open a session: ticket, reason, modules and 5 to 60 minutes. The company's owners get an email")
    public ResponseEntity<ApiResponse<Session>> open(@RequestBody SupportSessions.Open ask, Authentication me, HttpServletRequest http) { return ok(sessions.open(StaffPrincipal.of(me), ask, http.getRemoteAddr())); }

    @PostMapping("/{id}/link")
    @PreAuthorize("hasAuthority('ADMIN_TENANT_IMPERSONATE')")
    @Operation(summary = "A link that opens the company in the web app. It works once, within a minute")
    public ResponseEntity<ApiResponse<Link>> link(@PathVariable UUID id, Authentication me) { return ok(new Link(sessions.link(StaffPrincipal.of(me), id))); }

    @PostMapping("/{id}/end")
    @PreAuthorize("hasAnyAuthority('ADMIN_TENANT_IMPERSONATE', 'ADMIN_EMERGENCY_APPROVE')")
    @Operation(summary = "End a session, your own or somebody else's")
    public ResponseEntity<ApiResponse<Session>> end(@PathVariable UUID id, Authentication me) {
        sessions.end(id, StaffPrincipal.of(me).email());
        return ok(sessions.one(id));
    }

    @PostMapping("/emergencies")
    @PreAuthorize("hasAuthority('ADMIN_TENANT_IMPERSONATE')")
    @Operation(summary = "Ask for emergency access during a live incident. Someone else must agree within an hour")
    public ResponseEntity<ApiResponse<Session>> emergency(@RequestBody SupportSessions.Emergency ask, Authentication me, HttpServletRequest http) { return ok(sessions.askEmergency(StaffPrincipal.of(me), ask, http.getRemoteAddr())); }

    @PostMapping("/{id}/approve")
    @PreAuthorize("hasAuthority('ADMIN_EMERGENCY_APPROVE')")
    @Operation(summary = "Agree to the emergency access of someone else")
    public ResponseEntity<ApiResponse<Session>> approve(@PathVariable UUID id, Authentication me) { return ok(sessions.approve(StaffPrincipal.of(me), id)); }

    @PostMapping("/{id}/refuse")
    @PreAuthorize("hasAuthority('ADMIN_EMERGENCY_APPROVE')")
    @Operation(summary = "Refuse it, with a reason")
    public ResponseEntity<ApiResponse<Session>> refuse(@PathVariable UUID id, @RequestBody Text why, Authentication me) { return ok(sessions.refuse(StaffPrincipal.of(me), id, why.text())); }

    @PostMapping("/{id}/review")
    @PreAuthorize("hasAuthority('ADMIN_EMERGENCY_APPROVE')")
    @Operation(summary = "Review emergency access afterwards, within five working days, by someone other than the person who used it")
    public ResponseEntity<ApiResponse<Session>> review(@PathVariable UUID id, @RequestBody Text notes, Authentication me) { return ok(sessions.review(StaffPrincipal.of(me), id, notes.text())); }

    private static <T> ResponseEntity<ApiResponse<T>> ok(T data) { return ResponseEntity.ok(ApiResponse.success(data)); }
}
