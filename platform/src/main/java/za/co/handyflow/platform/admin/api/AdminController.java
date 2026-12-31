package za.co.handyflow.platform.admin.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.admin.application.internal.AdminAuthService;
import za.co.handyflow.platform.admin.application.internal.AdminReportingService;
import za.co.handyflow.platform.admin.application.internal.AdminService;
import za.co.handyflow.platform.admin.application.internal.AdminTenantDiagnosticService;
import za.co.handyflow.platform.admin.dto.*;
import za.co.handyflow.platform.shared.ApiResponse;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('ADMIN_TENANT_MANAGE')")
@Tag(name = "Admin Portal", description = "HandyFlow superadmin operations — staff only")
public class AdminController {

    private final AdminService adminService;
    private final AdminReportingService adminReportingService;
    private final AdminTenantDiagnosticService adminTenantDiagnosticService;
    private final AdminAuthService adminAuthService;
    private final za.co.handyflow.platform.admin.application.internal.PriceProposals prices;
    private final za.co.handyflow.platform.admin.application.internal.AdminStaff staff;

    public record NewStaff(String email, String fullName, String role, String firstPassword) {}

    // ── Dashboard ─────────────────────────────────────────────────────────────

    @GetMapping("/dashboard")
    @PreAuthorize("hasAuthority('ADMIN_TENANT_READ')")
    @Operation(summary = "Platform health snapshot — MRR, tenant counts, pilot expiry, top tenants")
    public ResponseEntity<ApiResponse<AdminDashboardResponse>> getDashboard() {
        return ResponseEntity.ok(ApiResponse.success(adminService.getDashboard()));
    }

    // ── Tenants ───────────────────────────────────────────────────────────────

    @GetMapping("/tenants")
    @PreAuthorize("hasAuthority('ADMIN_TENANT_READ')")
    @Operation(summary = "List all tenants — search, filter by status, sort by MRR or signup date")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> getTenants(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "created_at") String sortBy,
            @RequestParam(defaultValue = "0")  int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(ApiResponse.success(
                adminService.getTenants(search, status, sortBy, page, size)));
    }

    @GetMapping("/tenants/{slugOrId}")
    @PreAuthorize("hasAuthority('ADMIN_TENANT_READ')")
    @Operation(summary = "Tenant detail — modules, users, MRR, recent activity")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getTenantDetail(
            @PathVariable String slugOrId) {
        return ResponseEntity.ok(ApiResponse.success(
                adminService.getTenantDetail(slugOrId)));
    }

    @GetMapping("/tenants/{slugOrId}/diagnostics")
    @PreAuthorize("hasAuthority('ADMIN_TENANT_READ')")
    @Operation(summary = "Tenant health diagnostics — read-only checks for support triage")
    public ResponseEntity<ApiResponse<List<TenantDiagnosticCheck>>> getTenantDiagnostics(
            @PathVariable String slugOrId) {
        return ResponseEntity.ok(ApiResponse.success(
                adminTenantDiagnosticService.getDiagnostics(slugOrId)));
    }

    // ── Permission read-only flags (V287) ───────────────────────────────────
    // Own path, not /permissions — that collided with
    // AdminLookupController#getAllPermissions() (both on GET
    // /api/v1/admin/permissions), a genuine startup-blocking ambiguous-
    // mapping error caught by a real `mvn spring-boot:run` against a real
    // database, not something either sandbox testing or a green `mvn test`
    // run surfaces (Spring MVC only detects a route collision at actual
    // application-context startup). The two are legitimately different
    // endpoints for different purposes — this one exists specifically for
    // reviewing/toggling the read-only flag (id, description, is_read_only
    // return shape below; the lookup one returns id, name, description for
    // a module-creation permission picker) — so the fix is disambiguating
    // the path, not merging or removing either.

    @GetMapping("/permissions/read-only-flags")
    @PreAuthorize("hasAuthority('ADMIN_CATALOGUE_READ')")
    @Operation(summary = "List every permission and whether it's flagged read-only "
            + "(the authority set granted to admin impersonation sessions — see migration V287)")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> listPermissions() {
        return ResponseEntity.ok(ApiResponse.success(adminService.listPermissions()));
    }

    @PatchMapping("/permissions/{name}/read-only")
    @PreAuthorize("hasAuthority('ADMIN_SUPPORT_SCOPE_MANAGE')")
    @Operation(summary = "Set whether a permission is granted to admin impersonation sessions")
    public ResponseEntity<ApiResponse<Void>> setPermissionReadOnly(
            @PathVariable String name,
            @Valid @RequestBody SetPermissionReadOnlyRequest req,
            HttpServletRequest http) {
        adminService.setPermissionReadOnly(getAdminId(), getAdminEmail(), name, req.readOnly(), getIp(http));
        return ResponseEntity.ok(ApiResponse.success(
                "Permission " + name + " read-only set to " + req.readOnly(), null));
    }

    @PostMapping("/tenants/extend-pilot")
    @PreAuthorize("hasAuthority('ADMIN_TENANT_MANAGE')")
    @Operation(summary = "Extend pilot period for a tenant by N days")
    public ResponseEntity<ApiResponse<Void>> extendPilot(
            @Valid @RequestBody ExtendPilotRequest req,
            HttpServletRequest http) {
        adminService.extendPilot(getAdminId(), getAdminEmail(), req.tenantSlug(),
                req.days(), getIp(http));
        return ResponseEntity.ok(ApiResponse.success(
                "Pilot extended by " + req.days() + " days for " + req.tenantSlug(), null));
    }

    @PostMapping("/tenants/suspend")
    @PreAuthorize("hasAuthority('ADMIN_TENANT_MANAGE')")
    @Operation(summary = "Suspend a tenant account")
    public ResponseEntity<ApiResponse<Void>> suspendTenant(
            @Valid @RequestBody SuspendTenantRequest req,
            HttpServletRequest http) {
        adminService.suspendTenant(getAdminId(), getAdminEmail(),
                req.tenantSlug(), req.reason(), getIp(http));
        return ResponseEntity.ok(ApiResponse.success(
                "Tenant " + req.tenantSlug() + " suspended", null));
    }

    @PutMapping("/tenants/{slug}/usage-tier")
    @PreAuthorize("hasAuthority('ADMIN_PLAN_MANAGE')")
    @Operation(summary = "Set or clear a tenant's usage tier (seat and invoice limits shown in report mode)")
    public ResponseEntity<ApiResponse<Void>> setUsageTier(
            @PathVariable String slug,
            @RequestBody SetUsageTierRequest req,
            HttpServletRequest http) {
        adminService.setUsageTier(getAdminId(), getAdminEmail(), slug, req.tier(), req.reason(), getIp(http));
        return ResponseEntity.ok(ApiResponse.success("Usage tier updated for " + slug, null));
    }

    @PostMapping("/tenants/{slug}/reactivate")
    @PreAuthorize("hasAuthority('ADMIN_TENANT_MANAGE')")
    @Operation(summary = "Reactivate a suspended tenant")
    public ResponseEntity<ApiResponse<Void>> reactivateTenant(
            @PathVariable String slug,
            HttpServletRequest http) {
        adminService.reactivateTenant(getAdminId(), getAdminEmail(), slug, getIp(http));
        return ResponseEntity.ok(ApiResponse.success("Tenant " + slug + " reactivated", null));
    }

    @PostMapping("/tenants/{slug}/modules/{moduleKey}/activate")
    @PreAuthorize("hasAuthority('ADMIN_PLAN_MANAGE')")
    @Operation(summary = "Force-activate a module for a tenant")
    public ResponseEntity<ApiResponse<Void>> forceActivateModule(
            @PathVariable String slug,
            @PathVariable String moduleKey,
            HttpServletRequest http) {
        adminService.forceActivateModule(getAdminId(), getAdminEmail(),
                slug, moduleKey, getIp(http));
        return ResponseEntity.ok(ApiResponse.success(
                "Module " + moduleKey + " activated for " + slug, null));
    }

    @PostMapping("/tenants/{slug}/modules/{moduleKey}/deactivate")
    @PreAuthorize("hasAuthority('ADMIN_PLAN_MANAGE')")
    @Operation(summary = "Force-deactivate a module for a tenant")
    public ResponseEntity<ApiResponse<Void>> forceDeactivateModule(
            @PathVariable String slug,
            @PathVariable String moduleKey,
            HttpServletRequest http) {
        adminService.forceDeactivateModule(getAdminId(), getAdminEmail(),
                slug, moduleKey, getIp(http));
        return ResponseEntity.ok(ApiResponse.success(
                "Module " + moduleKey + " deactivated for " + slug, null));
    }

    // ── Pilot management ──────────────────────────────────────────────────────

    @GetMapping("/pilots/expiring")
    @PreAuthorize("hasAuthority('ADMIN_TENANT_READ')")
    @Operation(summary = "Tenants with trials expiring within N days (default 7)")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> getExpiringPilots(
            @RequestParam(defaultValue = "7") int days) {
        return ResponseEntity.ok(ApiResponse.success(
                adminService.getExpiringPilots(days)));
    }

    // ── Billing ───────────────────────────────────────────────────────────────

    @GetMapping("/billing/mrr")
    @PreAuthorize("hasAuthority('ADMIN_BILLING_READ')")
    @Operation(summary = "MRR breakdown by module — active count, trial count, revenue per module")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> getMrrBreakdown() {
        return ResponseEntity.ok(ApiResponse.success(adminReportingService.getModuleMetrics()));
    }

    @GetMapping("/billing/overdue")
    @PreAuthorize("hasAuthority('ADMIN_BILLING_READ')")
    @Operation(summary = "Overdue accounts — days past due, amount owed, grace period status")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> getOverdueAccounts() {
        return ResponseEntity.ok(ApiResponse.success(adminService.getOverdueAccounts()));
    }

    @PutMapping("/billing/modules/pricing")
    @PreAuthorize("hasAuthority('ADMIN_PRICING_MANAGE')")
    @Operation(summary = "Propose a new monthly price for a module. Nothing changes until someone else approves it")
    public ResponseEntity<ApiResponse<Map<String, Object>>> proposeModulePrice(@Valid @RequestBody UpdateModulePriceRequest req) {
        UUID id = prices.propose(getAdminId(), getAdminEmail(), req.moduleKey(), req.newPrice(), null);
        return ResponseEntity.ok(ApiResponse.success("The new price waits for someone else to approve it.", Map.of("proposalId", id, "state", "WAITING")));
    }

    @GetMapping("/billing/modules/pricing/proposals")
    @PreAuthorize("hasAuthority('ADMIN_BILLING_READ')")
    @Operation(summary = "Proposed module prices: waiting ones first")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> priceProposals() { return ResponseEntity.ok(ApiResponse.success(prices.latest())); }

    @PostMapping("/billing/modules/pricing/proposals/{id}/approve")
    @PreAuthorize("hasAuthority('ADMIN_PRICING_APPROVE')")
    @Operation(summary = "Approve a module price that someone else proposed. For new customers; a company that pays for the module keeps its price until it is ended with a notice (price-holds)")
    public ResponseEntity<ApiResponse<Void>> approveModulePrice(@PathVariable UUID id) {
        prices.approve(getAdminId(), getAdminEmail(), id);
        return ResponseEntity.ok(ApiResponse.success("The price is approved.", null));
    }

    @PostMapping("/billing/modules/pricing/proposals/{id}/refuse")
    @PreAuthorize("hasAnyAuthority('ADMIN_PRICING_APPROVE', 'ADMIN_PRICING_MANAGE')")
    @Operation(summary = "Refuse a proposed price, or withdraw your own")
    public ResponseEntity<ApiResponse<Void>> refuseModulePrice(@PathVariable UUID id) {
        prices.refuse(getAdminId(), getAdminEmail(), id);
        return ResponseEntity.ok(ApiResponse.success("Done", null));
    }

    // Incidents moved to PlatformInboxController (/api/v1/admin/inbox): the old endpoints bypassed Desk's visibility rules.

    @GetMapping("/admin-staff")
    @PreAuthorize("hasAuthority('ADMIN_STAFF_READ')")
    @Operation(summary = "List all admin users — used by incident assignment dropdown")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> getAdminStaff() {
        return ResponseEntity.ok(ApiResponse.success(adminService.getAdminStaff()));
    }

    @PostMapping("/admin-staff")
    @PreAuthorize("hasAuthority('ADMIN_STAFF_MANAGE')")
    @Operation(summary = "Add a HandyFlow staff member. They set up two-factor and choose their own password at the first sign-in")
    public ResponseEntity<ApiResponse<Map<String, Object>>> addStaff(@RequestBody NewStaff req) {
        return ResponseEntity.ok(ApiResponse.success(Map.of("id", staff.add(getAdminId(), getAdminEmail(), req.email(), req.fullName(), req.role(), req.firstPassword()))));
    }

    @PostMapping("/admin-staff/{adminUserId}/switch-off")
    @PreAuthorize("hasAuthority('ADMIN_STAFF_MANAGE')")
    @Operation(summary = "Switch off a staff member. Their support sessions end at once")
    public ResponseEntity<ApiResponse<Void>> switchOffStaff(@PathVariable UUID adminUserId) {
        staff.switchOff(getAdminId(), getAdminEmail(), adminUserId);
        return ResponseEntity.ok(ApiResponse.success("Switched off", null));
    }

    @PostMapping("/admin-staff/{adminUserId}/totp/reset")
    @PreAuthorize("hasAuthority('ADMIN_STAFF_MANAGE')")
    @Operation(summary = "Reset another admin's two-factor sign-in — a different platform owner only, with a reason; audited")
    public ResponseEntity<ApiResponse<Void>> resetTotp(
            @PathVariable UUID adminUserId,
            @Valid @RequestBody AdminTotpResetRequest req,
            HttpServletRequest http) {
        adminAuthService.resetTotp(getAdminId(), adminUserId, req.reason(), getIp(http));
        return ResponseEntity.ok(ApiResponse.success("Two-factor reset. It must be set up again at the next sign-in.", null));
    }

    // ── Reports ───────────────────────────────────────────────────────────────

    @GetMapping("/reports/module-adoption")
    @PreAuthorize("hasAuthority('ADMIN_CATALOGUE_READ')")
    @Operation(summary = "Module adoption report — active, trial, cancelled, conversion rate per module")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> getModuleAdoption() {
        return ResponseEntity.ok(ApiResponse.success(adminService.getModuleAdoptionReport()));
    }

    // ── Audit log ─────────────────────────────────────────────────────────────

    @GetMapping("/audit-log")
    @PreAuthorize("hasAuthority('ADMIN_AUDIT_READ')")
    @Operation(summary = "Superadmin audit trail — every admin action logged with who/what/when")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> getAuditLog(
            @RequestParam(required = false) String targetId,
            @RequestParam(defaultValue = "0")  int page,
            @RequestParam(defaultValue = "50") int size) {
        return ResponseEntity.ok(ApiResponse.success(
                adminService.getAuditLog(targetId, page, size)));
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private UUID getAdminId() {
        var auth = org.springframework.security.core.context.SecurityContextHolder
                .getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() != null)
            return UUID.fromString(auth.getPrincipal().toString());
        return UUID.fromString("00000000-0000-0000-0000-000000000001");
    }

    @SuppressWarnings("unchecked")
    private String getAdminEmail() {
        var auth = org.springframework.security.core.context.SecurityContextHolder
                .getContext().getAuthentication();
        if (auth != null && auth.getDetails() instanceof java.util.Map) {
            var d = (java.util.Map<String, String>) auth.getDetails();
            String e = d.get("email");
            if (e != null && !e.isBlank()) return e;
        }
        return "unknown-admin";
    }

    @SuppressWarnings("unchecked")
    private String getAdminFullName() {
        var auth = org.springframework.security.core.context.SecurityContextHolder
                .getContext().getAuthentication();
        if (auth != null && auth.getDetails() instanceof java.util.Map) {
            var d = (java.util.Map<String, String>) auth.getDetails();
            String n = d.get("fullName");
            if (n != null && !n.isBlank()) return n;
        }
        return "HandyFlow Support";
    }

    private String getIp(HttpServletRequest req) {
        String forwarded = req.getHeader("X-Forwarded-For");
        return forwarded != null ? forwarded.split(",")[0].trim() : req.getRemoteAddr();
    }
}
