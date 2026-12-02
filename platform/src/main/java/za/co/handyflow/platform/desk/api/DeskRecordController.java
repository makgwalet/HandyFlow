package za.co.handyflow.platform.desk.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.desk.application.internal.DeskRecordService;
import za.co.handyflow.platform.desk.dto.DeskRecordDtos.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

/** Problems, changes and major incidents. Reading needs DESK_READ; everything else needs DESK_MANAGE. */
@RestController
@RequestMapping("/api/v1/desk")
@RequiredArgsConstructor
@Tag(name = "Desk records")
public class DeskRecordController {

    private final DeskRecordService records;

    @GetMapping("/records")
    @PreAuthorize("hasAuthority('DESK_READ')")
    @Operation(summary = "List problems, changes and major incidents")
    public ResponseEntity<ApiResponse<List<Summary>>> list(@RequestParam(required = false) String kind,
                                                          @RequestParam(required = false) String status,
                                                          @RequestParam(required = false) String q) {
        return ResponseEntity.ok(ApiResponse.success(records.list(TenantContext.getTenantIdAsObject(), kind, status, q)));
    }

    @GetMapping("/records/{id}")
    @PreAuthorize("hasAuthority('DESK_READ')")
    public ResponseEntity<ApiResponse<Detail>> get(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success(records.get(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId())));
    }

    @PostMapping("/records")
    @PreAuthorize("hasAuthority('DESK_MANAGE')")
    public ResponseEntity<ApiResponse<Detail>> create(@RequestBody CreateRequest req) {
        return ResponseEntity.ok(ApiResponse.success(records.create(TenantContext.getTenantIdAsObject(), TenantContext.getCurrentUserId(), req)));
    }

    @PutMapping("/records/{id}")
    @PreAuthorize("hasAuthority('DESK_MANAGE')")
    public ResponseEntity<ApiResponse<Detail>> update(@PathVariable UUID id, @RequestBody UpdateRequest req) {
        return ResponseEntity.ok(ApiResponse.success(records.update(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId(), req)));
    }

    @PostMapping("/records/{id}/transition")
    @PreAuthorize("hasAuthority('DESK_MANAGE')")
    public ResponseEntity<ApiResponse<Detail>> transition(@PathVariable UUID id, @RequestBody TransitionRequest req) {
        return ResponseEntity.ok(ApiResponse.success(records.transition(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId(), req)));
    }

    @PostMapping("/records/{id}/decision")
    @PreAuthorize("hasAuthority('DESK_MANAGE')")
    @Operation(summary = "The named approver approves or rejects a submitted change")
    public ResponseEntity<ApiResponse<Detail>> decide(@PathVariable UUID id, @RequestBody DecisionRequest req) {
        return ResponseEntity.ok(ApiResponse.success(records.decide(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId(), req)));
    }

    @PostMapping("/records/{id}/notes")
    @PreAuthorize("hasAuthority('DESK_MANAGE')")
    public ResponseEntity<ApiResponse<Detail>> note(@PathVariable UUID id, @RequestBody NoteRequest req) {
        return ResponseEntity.ok(ApiResponse.success(records.addNote(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId(), req)));
    }

    @PostMapping("/records/{id}/tickets")
    @PreAuthorize("hasAuthority('DESK_MANAGE')")
    public ResponseEntity<ApiResponse<Detail>> link(@PathVariable UUID id, @RequestBody LinkRequest req) {
        return ResponseEntity.ok(ApiResponse.success(records.link(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId(), req)));
    }

    @DeleteMapping("/records/{id}/tickets/{ticketId}")
    @PreAuthorize("hasAuthority('DESK_MANAGE')")
    public ResponseEntity<ApiResponse<Detail>> unlink(@PathVariable UUID id, @PathVariable UUID ticketId) {
        return ResponseEntity.ok(ApiResponse.success(records.unlink(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId(), ticketId)));
    }

    @GetMapping("/tickets/{ticketId}/records")
    @PreAuthorize("hasAuthority('DESK_READ')")
    public ResponseEntity<ApiResponse<List<RecordRef>>> forTicket(@PathVariable UUID ticketId) {
        return ResponseEntity.ok(ApiResponse.success(records.forTicket(TenantContext.getTenantIdAsObject(), ticketId)));
    }
}
