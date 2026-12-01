package za.co.handyflow.platform.crm.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.LocalDate;
import java.time.ZoneId;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.crm.application.internal.OpportunityCsvRules;
import za.co.handyflow.platform.crm.application.internal.OpportunityExportService;
import za.co.handyflow.platform.shared.TenantContext;

/** CSV download of the opportunities. Same permission as the customer export. */
@RestController
@RequestMapping("/api/v1/crm/opportunities/export")
@RequiredArgsConstructor
@Tag(name = "CRM - Export", description = "Opportunity export")
public class OpportunityExportController {
    private static final ZoneId ZONE = ZoneId.of("Africa/Johannesburg");

    private final OpportunityExportService exportService;
    private final FeatureGuard featureGuard;

    @ModelAttribute
    public void requireCrmModule() { featureGuard.requireModule("crm"); }

    @GetMapping("/csv")
    @PreAuthorize("hasAuthority('CUSTOMER_EXPORT')")
    @Operation(summary = "Export opportunities as CSV (all, or open ones only with openOnly=true); UTF-8 with BOM for Excel")
    public void csv(HttpServletResponse response, @RequestParam(defaultValue = "false") boolean openOnly) throws IOException {
        response.setContentType("text/csv; charset=UTF-8");
        response.setHeader("Content-Disposition", "attachment; filename=\"" + OpportunityCsvRules.filename(openOnly, LocalDate.now(ZONE)) + "\"");
        response.setHeader("Cache-Control", "no-cache, no-store, must-revalidate");
        response.setHeader("Pragma", "no-cache");
        response.setHeader("Expires", "0");
        exportService.exportCsv(TenantContext.getTenantIdAsObject(), openOnly, response.getWriter());
    }
}
