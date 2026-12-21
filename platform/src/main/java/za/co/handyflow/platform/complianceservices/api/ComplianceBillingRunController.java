package za.co.handyflow.platform.complianceservices.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.complianceservices.application.internal.ComplianceAgreementService;
import za.co.handyflow.platform.complianceservices.application.internal.ComplianceBillingRunService;
import za.co.handyflow.platform.complianceservices.application.internal.ComplianceClientCustomerService;
import za.co.handyflow.platform.complianceservices.dto.AgreementDtos.EscalationRequest;
import za.co.handyflow.platform.complianceservices.dto.AgreementDtos.View;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.BusinessTime;
import za.co.handyflow.platform.shared.TenantContext;

import java.time.LocalDate;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/compliance-services")
@RequiredArgsConstructor
@Tag(name = "Compliance Services - Billing run", description = "Renew agreements and make bills for all clients at once, raise everything that is due, set the yearly increase, link a client to a customer")
public class ComplianceBillingRunController {

    private static final String MANAGE = "hasAnyAuthority('COMPLIANCE_SERVICES_MANAGE','COMPLIANCE_SERVICES_BILLING_MANAGE','COMPLIANCE_SERVICES_ADMIN')";
    private static final String CLIENT_MANAGE = "hasAnyAuthority('COMPLIANCE_SERVICES_MANAGE','COMPLIANCE_SERVICES_ADMIN')";

    private final ComplianceBillingRunService run;
    private final ComplianceAgreementService agreements;
    private final ComplianceClientCustomerService customers;
    private final FeatureGuard featureGuard;

    /** The same work the overnight run does, for this practice only, on demand. */
    @PostMapping("/billing/run")
    @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<ComplianceBillingRunService.Result>> runNow() {
        featureGuard.requireModule("complianceservices");
        return ResponseEntity.ok(ApiResponse.success("Agreements renewed and bills made",
                run.runForTenant(TenantContext.getTenantIdAsObject(), LocalDate.now(BusinessTime.DEFAULT_ZONE))));
    }

    /** Raises every bill that is due as a draft invoice. Nothing is issued; someone reviews each draft in Invoicing. */
    @PostMapping("/billing/raise-due")
    @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<ComplianceBillingRunService.RaiseResult>> raiseDue() {
        featureGuard.requireModule("complianceservices");
        return ResponseEntity.ok(ApiResponse.success("Draft invoices raised. Review and issue them in Invoicing",
                run.raiseDue(TenantContext.getTenantIdAsObject(), TenantContext.getCurrentUserId(), LocalDate.now(BusinessTime.DEFAULT_ZONE))));
    }

    @PutMapping("/clients/{clientId}/agreements/{id}/escalation")
    @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<View>> escalation(@PathVariable UUID clientId, @PathVariable UUID id, @RequestBody EscalationRequest request) {
        featureGuard.requireModule("complianceservices");
        return ResponseEntity.ok(ApiResponse.success("Yearly increase saved",
                agreements.setEscalation(TenantContext.getTenantIdAsObject(), clientId, id, request.percent(), LocalDate.now(BusinessTime.DEFAULT_ZONE))));
    }

    @PostMapping("/clients/{clientId}/crm-customer/create")
    @PreAuthorize(CLIENT_MANAGE)
    public ResponseEntity<ApiResponse<ComplianceClientCustomerService.Linked>> createCustomer(@PathVariable UUID clientId) {
        featureGuard.requireModule("complianceservices");
        return ResponseEntity.ok(ApiResponse.success("Added to CRM and linked",
                customers.createAndLink(TenantContext.getTenantIdAsObject(), clientId, TenantContext.getCurrentUserId())));
    }

    public record LinkRequest(UUID customerId) {}

    @PostMapping("/clients/{clientId}/crm-customer/link")
    @PreAuthorize(CLIENT_MANAGE)
    public ResponseEntity<ApiResponse<ComplianceClientCustomerService.Linked>> linkCustomer(@PathVariable UUID clientId, @RequestBody LinkRequest request) {
        featureGuard.requireModule("complianceservices");
        return ResponseEntity.ok(ApiResponse.success("Linked",
                customers.link(TenantContext.getTenantIdAsObject(), clientId, request.customerId(), TenantContext.getCurrentUserId())));
    }
}
