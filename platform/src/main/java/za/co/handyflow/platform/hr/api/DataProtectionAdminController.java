package za.co.handyflow.platform.hr.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.hr.application.internal.HrDataProtectionService;
import za.co.handyflow.platform.hr.dto.DataProtectionDtos;
import za.co.handyflow.platform.shared.ApiResponse;

/** Platform administrators encrypt the HR values that were saved before encryption was switched on. Nothing runs until they ask. */
@RestController
@RequestMapping("/api/v1/admin/hr/data-protection")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('ADMIN_SYSTEM_MANAGE')")
@Tag(name = "Admin HR data protection", description = "Encrypt HR details that were saved in plain text")
public class DataProtectionAdminController {

    private final HrDataProtectionService service;

    @GetMapping
    @PreAuthorize("hasAuthority('ADMIN_SYSTEM_READ')")
    @Operation(summary = "How many stored values are still in plain text, by column, across every company. Counts only")
    public ResponseEntity<ApiResponse<DataProtectionDtos.Status>> status() {
        return ResponseEntity.ok(ApiResponse.success(service.status()));
    }

    @PostMapping("/encrypt-existing")
    @Operation(summary = "Encrypt values saved before encryption was switched on. Safe to run again. Take a database backup first")
    public ResponseEntity<ApiResponse<DataProtectionDtos.Result>> encryptExisting(@RequestParam(defaultValue = "500") int batch,
                                                                                  @RequestParam(defaultValue = "20") int rounds) {
        return ResponseEntity.ok(ApiResponse.success("Done", service.encryptExisting(batch, rounds)));
    }
}
