package za.co.handyflow.platform.hr.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.hr.application.internal.UifDeclarationService;
import za.co.handyflow.platform.hr.dto.UifDeclarationDtos;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.nio.charset.StandardCharsets;
import java.security.Principal;
import java.util.UUID;

/**
 * The UIF declaration file in the Department's comma-delimited layout. A file for a person to check and submit themselves: nothing is sent from here.
 * It holds ID numbers, so only people who may export payroll can get it and it is never cached.
 */
@RestController
@RequestMapping("/api/v1/hr")
@RequiredArgsConstructor
@Tag(name = "UIF declaration", description = "The monthly UIF declaration file")
public class UifDeclarationController {

    private static final String READ = "T(za.co.handyflow.platform.hr.application.internal.PayrollAccess).canRead(authentication)";
    private static final String CONFIGURE = "T(za.co.handyflow.platform.hr.application.internal.PayrollAccess).canConfigure(authentication)";
    private static final String EXPORT = "T(za.co.handyflow.platform.hr.application.internal.PayrollAccess).canExport(authentication)";

    private final UifDeclarationService service;

    @GetMapping("/uif-declaration/settings")
    @PreAuthorize(READ)
    @Operation(summary = "The company's UIF reference number and declaration contact")
    public ResponseEntity<ApiResponse<UifDeclarationDtos.Settings>> settings() {
        return ResponseEntity.ok(ApiResponse.success(service.settings(TenantContext.getTenantIdAsObject())));
    }

    @PutMapping("/uif-declaration/settings")
    @PreAuthorize(CONFIGURE)
    @Operation(summary = "Set the UIF reference number, PAYE number and contact (each change is kept with a reason)")
    public ResponseEntity<ApiResponse<UifDeclarationDtos.Settings>> save(@RequestBody UifDeclarationDtos.SetSettings req, Principal principal) {
        return ResponseEntity.ok(ApiResponse.success("Saved", service.save(TenantContext.getTenantIdAsObject(), req, user(principal))));
    }

    @GetMapping("/emp201/{id}/uif-declaration/check")
    @PreAuthorize(EXPORT)
    @Operation(summary = "What needs a look before the UIF declaration file is submitted, with its totals")
    public ResponseEntity<ApiResponse<UifDeclarationDtos.Check>> check(@PathVariable UUID id, @RequestParam(defaultValue = "1") int fileNumber) {
        return ResponseEntity.ok().header("Cache-Control", "no-store")
                .body(ApiResponse.success(service.build(TenantContext.getTenantIdAsObject(), id, false, fileNumber).check()));
    }

    @GetMapping("/emp201/{id}/uif-declaration")
    @PreAuthorize(EXPORT)
    @Operation(summary = "Download the UIF declaration file. A TEST file unless live=true")
    public ResponseEntity<byte[]> download(@PathVariable UUID id, @RequestParam(defaultValue = "false") boolean live, @RequestParam(defaultValue = "1") int fileNumber) {
        UifDeclarationService.File f = service.build(TenantContext.getTenantIdAsObject(), id, live, fileNumber);
        return ResponseEntity.ok()
                .header("Content-Type", "text/plain; charset=US-ASCII")
                .header("Content-Disposition", "attachment; filename=\"" + f.filename() + "\"")
                .header("Cache-Control", "no-store")
                .body(f.content().getBytes(StandardCharsets.US_ASCII));
    }

    private static UUID user(Principal principal) {
        if (principal == null) return null;
        try { return UUID.fromString(principal.getName()); } catch (Exception e) { return null; }
    }
}
