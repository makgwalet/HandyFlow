package za.co.handyflow.platform.hr.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.hr.application.internal.EquityProfileService;
import za.co.handyflow.platform.hr.domain.model.EquityRules;
import za.co.handyflow.platform.hr.dto.EquityDtos;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.BusinessTime;
import za.co.handyflow.platform.shared.TenantContext;

import java.security.Principal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The Employment Equity workforce profile. Race, gender and disability make it sensitive: it needs the sensitive-records right as well as the reports right. */
@RestController
@RequestMapping("/api/v1/hr/equity")
@RequiredArgsConstructor
@Tag(name = "Employment equity", description = "Workforce profile by occupational level, gender and race")
public class EquityProfileController {

    private final EquityProfileService equity;

    @GetMapping("/profile")
    @PreAuthorize("hasAuthority('HR_SENSITIVE_READ') and hasAnyAuthority('HR_REPORT_READ','HR_MANAGE')")
    @Operation(summary = "People counted by occupational level, gender and race on a day (today if none is given)")
    public ResponseEntity<ApiResponse<EquityDtos.Profile>> profile(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOf) {
        return ResponseEntity.ok(ApiResponse.success(equity.profile(TenantContext.getTenantIdAsObject(), asOf == null ? BusinessTime.sastToday() : asOf)));
    }

    @GetMapping("/movement")
    @PreAuthorize("hasAuthority('HR_SENSITIVE_READ') and hasAnyAuthority('HR_REPORT_READ','HR_MANAGE')")
    @Operation(summary = "People who joined and people who left in a period (at most a year), by level, gender and race")
    public ResponseEntity<ApiResponse<EquityDtos.Movement>> movement(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                                                     @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ResponseEntity.ok().header("Cache-Control", "no-store").body(ApiResponse.success(equity.movement(TenantContext.getTenantIdAsObject(), from, to)));
    }

    @GetMapping("/pay")
    @PreAuthorize("hasAuthority('HR_SENSITIVE_READ') and hasAnyAuthority('HR_REPORT_READ','HR_MANAGE') and T(za.co.handyflow.platform.hr.application.internal.PayrollAccess).canRead(authentication)")
    @Operation(summary = "Annual basic pay by occupational level and group on a day: highest, lowest, mean and median")
    public ResponseEntity<ApiResponse<EquityDtos.Pay>> pay(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOf) {
        return ResponseEntity.ok().header("Cache-Control", "no-store").body(ApiResponse.success(equity.pay(TenantContext.getTenantIdAsObject(), asOf == null ? BusinessTime.sastToday() : asOf)));
    }

    @GetMapping("/people")
    @PreAuthorize("hasAuthority('HR_MANAGE')")
    @Operation(summary = "Current employees with the occupational level each has, for setting levels")
    public ResponseEntity<ApiResponse<Map<String, Object>>> people() {
        List<EquityDtos.Person> people = equity.people(TenantContext.getTenantIdAsObject(), BusinessTime.sastToday());
        return ResponseEntity.ok(ApiResponse.success(Map.of("people", people, "levels", EquityRules.LEVELS)));
    }

    @PutMapping("/people/{employeeId}/level")
    @PreAuthorize("hasAuthority('HR_MANAGE')")
    @Operation(summary = "Set or clear one employee's occupational level")
    public ResponseEntity<ApiResponse<Void>> setLevel(@PathVariable UUID employeeId, @RequestBody EquityDtos.LevelRequest req, Principal principal) {
        equity.setLevel(TenantContext.getTenantIdAsObject(), employeeId, req.level(), user(principal));
        return ResponseEntity.ok(ApiResponse.success("Occupational level saved", null));
    }

    private static UUID user(Principal principal) {
        if (principal == null) return null;
        try { return UUID.fromString(principal.getName()); } catch (Exception e) { return null; }
    }
}
