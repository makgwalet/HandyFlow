package za.co.handyflow.platform.payrollbureau.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.payrollbureau.application.internal.PayInputService;
import za.co.handyflow.platform.payrollbureau.dto.PayInputDtos.*;
import za.co.handyflow.platform.shared.ApiResponse;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Client side of input collection, for portal users with access to the client. */
@RestController
@RequestMapping("/api/v1/payroll-bureau/portal/clients/{clientId}")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('PORTAL_USER')")
@Tag(name = "Payroll Bureau Client Portal Inputs", description = "What the client sends for each pay period")
public class PayrollBureauPortalInputController {

    private final PayInputService inputService;

    @GetMapping("/input-periods")
    @Operation(summary = "Input periods the bureau has opened for this client")
    public ResponseEntity<ApiResponse<List<Period>>> periods(@PathVariable UUID clientId) {
        return ResponseEntity.ok(ApiResponse.success(inputService.myPeriods(portalUserId(), clientId, LocalDate.now())));
    }

    @GetMapping("/input-options")
    @Operation(summary = "Employees and pay items the client can choose from")
    public ResponseEntity<ApiResponse<Options>> options(@PathVariable UUID clientId) {
        return ResponseEntity.ok(ApiResponse.success(inputService.options(portalUserId(), clientId)));
    }

    @GetMapping("/input-periods/{periodId}")
    @Operation(summary = "One period with the lines sent so far")
    public ResponseEntity<ApiResponse<PeriodDetail>> detail(@PathVariable UUID clientId, @PathVariable UUID periodId) {
        return ResponseEntity.ok(ApiResponse.success(inputService.myPeriod(portalUserId(), clientId, periodId, LocalDate.now())));
    }

    @PostMapping("/input-periods/{periodId}/lines")
    @Operation(summary = "Add a line: pay item, new starter, leaver, or salary or bank change")
    public ResponseEntity<ApiResponse<PeriodDetail>> addLine(@PathVariable UUID clientId, @PathVariable UUID periodId, @RequestBody AddLineRequest req) {
        return ResponseEntity.ok(ApiResponse.success(inputService.addLine(portalUserId(), clientId, periodId, req, LocalDate.now())));
    }

    @DeleteMapping("/input-periods/{periodId}/lines/{lineId}")
    @Operation(summary = "Remove a line while the period is open")
    public ResponseEntity<ApiResponse<PeriodDetail>> removeLine(@PathVariable UUID clientId, @PathVariable UUID periodId, @PathVariable UUID lineId) {
        return ResponseEntity.ok(ApiResponse.success(inputService.removeLine(portalUserId(), clientId, periodId, lineId, LocalDate.now())));
    }

    @PutMapping("/input-periods/{periodId}/notes")
    @Operation(summary = "Notes for the consultant")
    public ResponseEntity<ApiResponse<PeriodDetail>> notes(@PathVariable UUID clientId, @PathVariable UUID periodId, @RequestBody NotesRequest req) {
        return ResponseEntity.ok(ApiResponse.success(inputService.setNotes(portalUserId(), clientId, periodId, req == null ? null : req.notes(), LocalDate.now())));
    }

    @PostMapping("/input-periods/{periodId}/submit")
    @Operation(summary = "Send the period to the bureau")
    public ResponseEntity<ApiResponse<PeriodDetail>> submit(@PathVariable UUID clientId, @PathVariable UUID periodId) {
        return ResponseEntity.ok(ApiResponse.success(inputService.submit(portalUserId(), clientId, periodId, LocalDate.now())));
    }

    @PostMapping("/input-periods/{periodId}/reopen")
    @Operation(summary = "Take a submission back to edit it, before the cut-off and before the bureau starts")
    public ResponseEntity<ApiResponse<PeriodDetail>> reopen(@PathVariable UUID clientId, @PathVariable UUID periodId) {
        return ResponseEntity.ok(ApiResponse.success(inputService.myReopen(portalUserId(), clientId, periodId, LocalDate.now())));
    }

    private UUID portalUserId() {
        return UUID.fromString(SecurityContextHolder.getContext().getAuthentication().getPrincipal().toString());
    }
}
