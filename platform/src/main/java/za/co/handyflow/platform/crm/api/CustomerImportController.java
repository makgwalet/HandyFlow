package za.co.handyflow.platform.crm.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import za.co.handyflow.platform.crm.application.internal.CustomerImportService;
import za.co.handyflow.platform.crm.dto.ImportJobResult;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.UUID;

/**
 * The two calls the Import CSV screen makes. They did not exist: the screen posted to /import and got a 404, and the
 * import service was never called by anything.
 *
 * POST returns 202 with the job as it stands (PENDING); the screen then polls GET until it is DONE or FAILED. The file is
 * processed on the CRM's background pool, not inside the request.
 */
@RestController
@RequestMapping("/api/v1/crm/customers/import")
@RequiredArgsConstructor
@Tag(name = "CRM - Import", description = "Bulk customer import from CSV")
public class CustomerImportController {

    private final CustomerImportService importService;

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('CUSTOMER_CREATE')")
    @Operation(summary = "Start importing customers from a CSV file (comma, semicolon or tab separated) or the first sheet of an Excel .xlsx file; returns the job to poll")
    public ResponseEntity<ApiResponse<ImportJobResult>> start(@RequestParam("file") MultipartFile file) {
        var tenantId = TenantContext.getTenantIdAsObject();
        String name = file.getOriginalFilename();
        if (!za.co.handyflow.platform.crm.application.internal.ImportFile.allowedName(name)) {
            throw new IllegalArgumentException(za.co.handyflow.platform.crm.application.internal.ImportFile.NAME_PROBLEM);
        }
        UUID jobId = importService.startImport(tenantId, file, TenantContext.getCurrentUserId());
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(ApiResponse.success("Import started", importService.getJobStatus(tenantId, jobId)));
    }

    @GetMapping("/{jobId}")
    @PreAuthorize("hasAuthority('CUSTOMER_CREATE')")
    @Operation(summary = "Where an import stands, with the reason for every row that was skipped")
    public ResponseEntity<ApiResponse<ImportJobResult>> status(@PathVariable UUID jobId) {
        return ResponseEntity.ok(ApiResponse.success(importService.getJobStatus(TenantContext.getTenantIdAsObject(), jobId)));
    }
}
