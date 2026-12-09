package za.co.handyflow.platform.auditpractice.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.auditpractice.application.internal.AuditPracticeService;
import za.co.handyflow.platform.auditpractice.application.internal.AuditPracticeService.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

/** The audit firm's register: profile, offices, staff, clients, entities, contacts. */
@RestController
@RequestMapping("/api/v1/audit-practice")
@RequiredArgsConstructor
@Tag(name = "Audit Practice")
public class AuditPracticeController {

    public record OfficeBody(String name, String address, Boolean active) {}
    public record MemberBody(UUID userId, String role, UUID officeId) {}
    public record ActiveBody(boolean active) {}
    public record ClientBody(String name, String registrationNo, String industry, String status, String notes) {}

    private static final String READ = "hasAnyAuthority('AUDITPRACTICE_READ','AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";
    private static final String MANAGE = "hasAnyAuthority('AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";
    private static final String ADMIN = "hasAuthority('AUDITPRACTICE_ADMIN')";

    private final AuditPracticeService service;
    private final FeatureGuard featureGuard;

    private za.co.handyflow.platform.shared.TenantId tenant() {
        featureGuard.requireModule("externalaudit");
        return TenantContext.getTenantIdAsObject();
    }

    // firm
    @GetMapping("/firm") @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<Firm>> firm() { return ResponseEntity.ok(ApiResponse.success(service.firm(tenant()))); }

    @PutMapping("/firm") @PreAuthorize(ADMIN)
    public ResponseEntity<ApiResponse<Firm>> saveFirm(@RequestBody Firm f) { return ResponseEntity.ok(ApiResponse.success(service.saveFirm(tenant(), f, TenantContext.getCurrentUserId()))); }

    // offices
    @GetMapping("/offices") @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<List<Office>>> offices() { return ResponseEntity.ok(ApiResponse.success(service.offices(tenant()))); }

    @PostMapping("/offices") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Office>> createOffice(@RequestBody OfficeBody b) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Office added", service.createOffice(tenant(), b.name(), b.address())));
    }

    @PutMapping("/offices/{id}") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Office>> updateOffice(@PathVariable UUID id, @RequestBody OfficeBody b) {
        return ResponseEntity.ok(ApiResponse.success(service.updateOffice(tenant(), id, b.name(), b.address(), b.active() == null || b.active())));
    }

    // staff
    @GetMapping("/members") @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<List<Member>>> members() { return ResponseEntity.ok(ApiResponse.success(service.members(tenant()))); }

    @PostMapping("/members") @PreAuthorize(ADMIN)
    public ResponseEntity<ApiResponse<Member>> addMember(@RequestBody MemberBody b) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Role added",
                service.addMember(tenant(), b.userId(), b.role(), b.officeId(), TenantContext.getCurrentUserId())));
    }

    @PutMapping("/members/{id}/active") @PreAuthorize(ADMIN)
    public ResponseEntity<ApiResponse<Void>> memberActive(@PathVariable UUID id, @RequestBody ActiveBody b) {
        service.setMemberActive(tenant(), id, b.active());
        return ResponseEntity.ok(ApiResponse.success("Saved", null));
    }

    @GetMapping("/users") @PreAuthorize(ADMIN)
    public ResponseEntity<ApiResponse<List<UserRow>>> users() { return ResponseEntity.ok(ApiResponse.success(service.users(tenant()))); }

    // clients
    @GetMapping("/clients") @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<List<ClientRow>>> clients() { return ResponseEntity.ok(ApiResponse.success(service.clients(tenant()))); }

    @PostMapping("/clients") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<ClientDetail>> createClient(@RequestBody ClientBody b) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Client added",
                service.createClient(tenant(), b.name(), b.registrationNo(), b.industry(), b.notes(), TenantContext.getCurrentUserId())));
    }

    @GetMapping("/clients/{id}") @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<ClientDetail>> client(@PathVariable UUID id) { return ResponseEntity.ok(ApiResponse.success(service.client(tenant(), id))); }

    @PutMapping("/clients/{id}") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<ClientDetail>> updateClient(@PathVariable UUID id, @RequestBody ClientBody b) {
        return ResponseEntity.ok(ApiResponse.success(service.updateClient(tenant(), id, b.name(), b.registrationNo(), b.industry(), b.status() == null ? "ACTIVE" : b.status(), b.notes())));
    }

    @PostMapping("/clients/{id}/entities") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<ClientDetail>> addEntity(@PathVariable UUID id, @RequestBody Entity e) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Entity added", service.addEntity(tenant(), id, e)));
    }

    @PutMapping("/entities/{id}") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<ClientDetail>> updateEntity(@PathVariable UUID id, @RequestBody Entity e) {
        return ResponseEntity.ok(ApiResponse.success(service.updateEntity(tenant(), id, e)));
    }

    @PostMapping("/clients/{id}/contacts") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<ClientDetail>> addContact(@PathVariable UUID id, @RequestBody Contact c) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Contact added", service.addContact(tenant(), id, c)));
    }

    @PutMapping("/contacts/{id}") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<ClientDetail>> updateContact(@PathVariable UUID id, @RequestBody Contact c) {
        return ResponseEntity.ok(ApiResponse.success(service.updateContact(tenant(), id, c)));
    }
}
