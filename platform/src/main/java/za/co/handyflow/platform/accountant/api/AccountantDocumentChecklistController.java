package za.co.handyflow.platform.accountant.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.accountant.application.internal.DocumentChecklistService;
import za.co.handyflow.platform.accountant.dto.DocumentRequestResponse;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** A starting checklist of documents for a client and year, matched against files and requests by name only. */
@RestController
@RequestMapping("/api/v1/accountant/clients/{clientId}/document-checklist")
@RequiredArgsConstructor
@Tag(name = "Accountant - document checklist")
public class AccountantDocumentChecklistController {

    private final DocumentChecklistService checklists;

    public record RequestMissing(Integer year, LocalDate dueDate, List<String> keys) {}

    @GetMapping
    @PreAuthorize("hasAnyAuthority('ACCOUNTANT_CLIENT_READ', 'ACCOUNTANT_READ')")
    @Operation(summary = "Which usual documents have been received, asked for, or are still missing for the year (default: the latest year that has ended)")
    public ResponseEntity<ApiResponse<DocumentChecklistService.Checklist>> get(@PathVariable UUID clientId, @RequestParam(required = false) Integer year) {
        return ResponseEntity.ok(ApiResponse.success("Success", checklists.checklist(TenantContext.getTenantIdAsObject(), clientId, year, LocalDate.now())));
    }

    @PostMapping("/request")
    @PreAuthorize("hasAnyAuthority('ACCOUNTANT_CLIENT_WRITE', 'ACCOUNTANT_WRITE')")
    @Operation(summary = "Ask the client for what is still missing, as one document request (the client is emailed like any other request)")
    public ResponseEntity<ApiResponse<DocumentRequestResponse>> request(@PathVariable UUID clientId, @RequestBody RequestMissing r) {
        return ResponseEntity.ok(ApiResponse.success("Requested", checklists.requestMissing(TenantContext.getTenantIdAsObject(), clientId, r.year(),
                r.dueDate(), r.keys(), TenantContext.getCurrentUserId(), LocalDate.now())));
    }
}
