package za.co.handyflow.platform.compliancetender.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.compliancetender.application.internal.PreferencePointRules;
import za.co.handyflow.platform.compliancetender.dto.PreferencePointsRequest;
import za.co.handyflow.platform.compliancetender.dto.PreferencePointsResponse;
import za.co.handyflow.platform.shared.ApiResponse;

import java.math.BigDecimal;

@RestController
@RequestMapping("/api/v1/compliance/preference-points")
@RequiredArgsConstructor
@Tag(name = "Compliance - Preference points", description = "80/20 and 90/10 scoring, a calculator that stores nothing")
public class TenderPreferencePointsController {

    private final FeatureGuard featureGuard;

    @PostMapping
    @PreAuthorize("hasAnyAuthority('COMPLIANCE_READ','COMPLIANCE_MANAGE','COMPLIANCE_ADMIN')")
    @Operation(summary = "Score a bid under the 80/20 or 90/10 preference point system")
    public ResponseEntity<ApiResponse<PreferencePointsResponse>> calculate(@Valid @RequestBody PreferencePointsRequest req) {
        featureGuard.requireModule("compliancetender");
        String system = PreferencePointRules.systemFor(req.estimatedValue());
        if (system == null) {
            return ResponseEntity.ok(ApiResponse.success(new PreferencePointsResponse(false, null, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                    "Give the tender's estimated value (VAT included) so the 80/20 or 90/10 system can be chosen.")));
        }
        BigDecimal pref = req.preferencePoints() != null ? req.preferencePoints()
                : PreferencePointRules.bbbeePoints(system, req.bbbeeLevel() == null ? 0 : req.bbbeeLevel());
        BigDecimal lowest = req.lowestPrice() != null ? req.lowestPrice() : req.ourPrice();
        PreferencePointRules.Score s;
        try {
            s = PreferencePointRules.score(system, req.ourPrice(), lowest, pref);
        } catch (IllegalArgumentException e) {
            throw new HandyFlowException(e.getMessage(), HttpStatus.BAD_REQUEST, "PREFERENCE_POINTS_INVALID");
        }
        String note = req.lowestPrice() == null ? "No lowest price given, so ours is treated as the lowest and scores full price points." : null;
        if (req.estimatedValue().compareTo(PreferencePointRules.MIN_VALUE) < 0) {
            String small = "Under R30 000 many organs of state buy by quotation rather than by tender; the tender document says whether points apply.";
            note = note == null ? small : note + " " + small;
        }
        return ResponseEntity.ok(ApiResponse.success(new PreferencePointsResponse(true, system, s.pricePoints(), s.preferencePoints(), s.total(),
                BigDecimal.valueOf(PreferencePointRules.pricePointsAvailable(system)), BigDecimal.valueOf(PreferencePointRules.preferencePointsAvailable(system)), note)));
    }
}
