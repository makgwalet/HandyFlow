package za.co.handyflow.platform.bookkeeping.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.bookkeeping.application.internal.BkJournalService;
import za.co.handyflow.platform.bookkeeping.dto.BkJournalEntryResponse;
import za.co.handyflow.platform.bookkeeping.dto.CreateBkJournalEntryRequest;
import za.co.handyflow.platform.bookkeeping.dto.UpdateBkJournalEntryRequest;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/bookkeeping")
@RequiredArgsConstructor
@Tag(name = "Bookkeeping - Journal", description = "A client's own DRAFT->POSTED journal, period-locked")
public class BkJournalController {

    public record PostRequest(String reason) {}
    public record DiscardRequest(String reason) {}
    public record ReverseRequest(java.time.LocalDate date, String reason) {}

    private final BkJournalService journalService;
    private final FeatureGuard featureGuard;

    @GetMapping("/clients/{clientId}/journal-entries")
    @PreAuthorize("hasAnyAuthority('BOOKKEEPING_READ','BOOKKEEPING_MANAGE','BOOKKEEPING_ADMIN')")
    public ResponseEntity<ApiResponse<Page<BkJournalEntryResponse>>> getJournalEntries(
            @PathVariable UUID clientId, @PageableDefault(size = 20) Pageable pageable) {
        featureGuard.requireModule("bookkeeping");
        return ResponseEntity.ok(ApiResponse.success(
                journalService.getJournalEntries(TenantContext.getTenantIdAsObject(), clientId, pageable)));
    }

    @GetMapping("/clients/{clientId}/journal-checks")
    @PreAuthorize("hasAnyAuthority('BOOKKEEPING_READ','BOOKKEEPING_MANAGE','BOOKKEEPING_ADMIN')")
    public ResponseEntity<ApiResponse<BkJournalService.JournalCheck>> check(@PathVariable UUID clientId) {
        featureGuard.requireModule("bookkeeping");
        return ResponseEntity.ok(ApiResponse.success(journalService.check(TenantContext.getTenantIdAsObject(), clientId)));
    }

    @GetMapping("/journal-entries/{id}")
    @PreAuthorize("hasAnyAuthority('BOOKKEEPING_READ','BOOKKEEPING_MANAGE','BOOKKEEPING_ADMIN')")
    public ResponseEntity<ApiResponse<BkJournalEntryResponse>> getJournalEntry(@PathVariable UUID id) {
        featureGuard.requireModule("bookkeeping");
        return ResponseEntity.ok(ApiResponse.success(journalService.getJournalEntry(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/journal-entries")
    @PreAuthorize("hasAnyAuthority('BOOKKEEPING_MANAGE','BOOKKEEPING_ADMIN')")
    public ResponseEntity<ApiResponse<BkJournalEntryResponse>> createJournal(@Valid @RequestBody CreateBkJournalEntryRequest request) {
        featureGuard.requireModule("bookkeeping");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Journal entry created",
                journalService.createJournal(TenantContext.getTenantIdAsObject(), TenantContext.getCurrentUserId(), request)));
    }

    @PutMapping("/journal-entries/{id}")
    @PreAuthorize("hasAnyAuthority('BOOKKEEPING_MANAGE','BOOKKEEPING_ADMIN')")
    @io.swagger.v3.oas.annotations.Operation(summary = "Change a draft journal's date, words and lines in place. Only drafts; a posted journal is reversed. Recorded in the audit trail.")
    public ResponseEntity<ApiResponse<BkJournalEntryResponse>> updateJournal(@PathVariable UUID id, @Valid @RequestBody UpdateBkJournalEntryRequest request) {
        featureGuard.requireModule("bookkeeping");
        return ResponseEntity.ok(ApiResponse.success("Draft journal updated",
                journalService.update(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId(), request)));
    }

    @PostMapping("/journal-entries/{id}/post")
    @PreAuthorize("hasAnyAuthority('BOOKKEEPING_JOURNAL_POST','BOOKKEEPING_ADMIN')")
    public ResponseEntity<ApiResponse<BkJournalEntryResponse>> postJournalEntry(@PathVariable UUID id,
            @RequestBody(required = false) PostRequest request) {
        featureGuard.requireModule("bookkeeping");
        return ResponseEntity.ok(ApiResponse.success("Journal entry posted",
                journalService.postJournalEntry(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId(),
                        request == null ? null : request.reason())));
    }

    @PostMapping("/journal-entries/{id}/reverse")
    @PreAuthorize("hasAnyAuthority('BOOKKEEPING_JOURNAL_POST','BOOKKEEPING_ADMIN')")
    @io.swagger.v3.oas.annotations.Operation(summary = "Reverse a posted journal with a new posted journal that swaps every debit and credit. A reason is required; the date defaults to the original date.")
    public ResponseEntity<ApiResponse<BkJournalEntryResponse>> reverse(@PathVariable UUID id, @RequestBody ReverseRequest request) {
        featureGuard.requireModule("bookkeeping");
        return ResponseEntity.ok(ApiResponse.success("Journal reversed", journalService.reverse(TenantContext.getTenantIdAsObject(), id,
                TenantContext.getCurrentUserId(), request.date(), request.reason())));
    }

    @PostMapping("/journal-entries/{id}/discard")
    @PreAuthorize("hasAnyAuthority('BOOKKEEPING_MANAGE','BOOKKEEPING_ADMIN')")
    @io.swagger.v3.oas.annotations.Operation(summary = "Delete a draft journal so it can be made again. Only drafts; a posted journal is reversed instead. A reason is optional and goes in the audit trail.")
    public ResponseEntity<ApiResponse<Void>> discard(@PathVariable UUID id, @RequestBody(required = false) DiscardRequest request) {
        featureGuard.requireModule("bookkeeping");
        journalService.discard(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId(), request == null ? null : request.reason());
        return ResponseEntity.ok(ApiResponse.success("Draft journal deleted", null));
    }
}
