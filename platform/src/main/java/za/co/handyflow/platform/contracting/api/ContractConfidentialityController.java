package za.co.handyflow.platform.contracting.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.contracting.application.internal.ContractConfidentiality;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/contracts/{contractId}/confidentiality")
@RequiredArgsConstructor
@Tag(name = "Contract confidentiality")
public class ContractConfidentialityController {

    private static final String READ = "hasAnyAuthority('CONTRACTS_READ','CONTRACTS_MANAGE','CONTRACTS_ADMIN')";
    private static final String CHANGE = "hasAnyAuthority('CONTRACTS_MANAGE','CONTRACTS_ADMIN','CONTRACTS_CONFIDENTIAL')";

    private final ContractConfidentiality confidentiality;

    public record View(boolean confidential, UUID creator, List<UUID> named, boolean canChange) {}
    public record ChangeRequest(boolean confidential, List<UUID> named) {}

    @GetMapping
    @PreAuthorize(READ)
    @Operation(summary = "Is this contract confidential, and who is named on it")
    public ResponseEntity<ApiResponse<View>> get(@PathVariable UUID contractId) {
        var s = confidentiality.state(TenantContext.getTenantIdAsObject(), contractId)
                .orElseThrow(() -> new HandyFlowException("Contract not found", org.springframework.http.HttpStatus.NOT_FOUND, "NOT_FOUND"));
        UUID me = TenantContext.getCurrentUserId();
        boolean can = za.co.handyflow.platform.contracting.domain.model.ConfidentialityRules.canChange(s.creator(), me, ContractConfidentiality.holdsOverride());
        return ResponseEntity.ok(ApiResponse.success("Success", new View(s.confidential(), s.creator(), s.named(), can)));
    }

    @PutMapping
    @PreAuthorize(CHANGE)
    @Operation(summary = "Make a contract confidential (or ordinary) and say who else may open it")
    public ResponseEntity<ApiResponse<View>> change(@PathVariable UUID contractId, @RequestBody ChangeRequest req) {
        UUID me = TenantContext.getCurrentUserId();
        boolean override = ContractConfidentiality.holdsOverride();
        var s = confidentiality.change(TenantContext.getTenantIdAsObject(), contractId, me, override, req.confidential(), req.named());
        return ResponseEntity.ok(ApiResponse.success("Saved", new View(s.confidential(), s.creator(), s.named(), true)));
    }
}
