package za.co.handyflow.platform.hr.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.hr.application.internal.PayslipDeliveryService;
import za.co.handyflow.platform.hr.dto.PayslipDeliveryDtos;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.security.Principal;
import java.util.UUID;

/** Payslips by e-mail (off until switched on) and a pack of a finalised run's payslips. Both hold everyone's pay, so they need the export right. */
@RestController
@RequestMapping("/api/v1/hr")
@RequiredArgsConstructor
@Tag(name = "Payslip delivery", description = "E-mail payslips and download a run pack")
public class PayslipDeliveryController {

    private static final String READ = "T(za.co.handyflow.platform.hr.application.internal.PayrollAccess).canRead(authentication)";
    private static final String CONFIGURE = "T(za.co.handyflow.platform.hr.application.internal.PayrollAccess).canConfigure(authentication)";
    private static final String EXPORT = "T(za.co.handyflow.platform.hr.application.internal.PayrollAccess).canExport(authentication)";

    private final PayslipDeliveryService service;

    @GetMapping("/payslip-delivery/settings")
    @PreAuthorize(READ)
    @Operation(summary = "Whether payslips may be e-mailed")
    public ResponseEntity<ApiResponse<PayslipDeliveryDtos.Settings>> settings() {
        return ResponseEntity.ok(ApiResponse.success(service.settings(TenantContext.getTenantIdAsObject())));
    }

    @PutMapping("/payslip-delivery/settings")
    @PreAuthorize(CONFIGURE)
    @Operation(summary = "Turn e-mailing payslips on or off (each change is kept with a reason)")
    public ResponseEntity<ApiResponse<PayslipDeliveryDtos.Settings>> save(@RequestBody PayslipDeliveryDtos.SetSettings req, Principal principal) {
        return ResponseEntity.ok(ApiResponse.success("Saved", service.save(TenantContext.getTenantIdAsObject(), req, user(principal))));
    }

    @GetMapping("/pay-runs/{id}/payslip-delivery")
    @PreAuthorize(EXPORT)
    @Operation(summary = "For each payslip of a finalised run: whether it was e-mailed (the address is masked)")
    public ResponseEntity<ApiResponse<PayslipDeliveryDtos.Status>> status(@PathVariable UUID id) {
        return ResponseEntity.ok().header("Cache-Control", "no-store").body(ApiResponse.success(service.status(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/pay-runs/{id}/payslip-delivery/send")
    @PreAuthorize(EXPORT)
    @Operation(summary = "E-mail the payslips of a finalised run (in batches). People already sent to are skipped unless resend=true")
    public ResponseEntity<ApiResponse<PayslipDeliveryDtos.SendResult>> send(@PathVariable UUID id, @RequestParam(defaultValue = "false") boolean resend, Principal principal) {
        return ResponseEntity.ok(ApiResponse.success(service.send(TenantContext.getTenantIdAsObject(), id, resend, user(principal))));
    }

    @GetMapping("/pay-runs/{id}/payslip-pack")
    @PreAuthorize(EXPORT)
    @Operation(summary = "Download every payslip of a finalised run as a ZIP of PDFs")
    public ResponseEntity<byte[]> pack(@PathVariable UUID id) {
        byte[] zip = service.pack(TenantContext.getTenantIdAsObject(), id);
        return ResponseEntity.ok().header("Content-Type", "application/zip").header("Cache-Control", "no-store")
                .header("Content-Disposition", "attachment; filename=\"payslips-" + id.toString().substring(0, 8) + ".zip\"").body(zip);
    }

    private static UUID user(Principal principal) {
        if (principal == null) return null;
        try { return UUID.fromString(principal.getName()); } catch (Exception e) { return null; }
    }
}
