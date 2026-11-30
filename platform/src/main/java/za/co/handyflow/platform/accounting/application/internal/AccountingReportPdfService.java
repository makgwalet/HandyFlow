package za.co.handyflow.platform.accounting.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.identity.TenantDetails;
import za.co.handyflow.platform.identity.TenantFacade;
import za.co.handyflow.platform.invoicing.application.internal.DocumentBrandingProvider;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.document.DocumentRenderer;

import java.time.LocalDate;
import java.util.Map;

/**
 * PDF exports of the financial reports: profit and loss, balance sheet, trial balance, VAT201 and receivables ageing.
 * The layout lives in {@code resources/documents/accounting-report.html}; wording, signs and sums in {@link AccountingReportModel}.
 * This class gathers the data and hands it to the document renderer.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AccountingReportPdfService {

    private final AccountingClock          acctClock;
    private final AccountingService        accountingService;
    private final TenantFacade             tenantFacade;
    private final DocumentRenderer         renderer;
    private final DocumentBrandingProvider brandingProvider;

    public byte[] generateProfitAndLoss(TenantId tenantId, LocalDate from, LocalDate to) {
        TenantDetails tenant = resolveTenant(tenantId);
        var report = accountingService.getProfitAndLoss(tenantId, from, to);
        return render(tenantId, tenant, AccountingReportModel.financial(report, tenant.companyName(), tenant.vatNumber(), from, to, today(tenantId)));
    }

    public byte[] generateBalanceSheet(TenantId tenantId, LocalDate from, LocalDate to) {
        TenantDetails tenant = resolveTenant(tenantId);
        var report = accountingService.getBalanceSheet(tenantId, from, to);
        return render(tenantId, tenant, AccountingReportModel.financial(report, tenant.companyName(), tenant.vatNumber(), from, to, today(tenantId)));
    }

    public byte[] generateTrialBalance(TenantId tenantId, LocalDate from, LocalDate to) {
        TenantDetails tenant = resolveTenant(tenantId);
        var report = accountingService.getTrialBalance(tenantId, from, to);
        return render(tenantId, tenant, AccountingReportModel.trialBalance(report, tenant.companyName(), from, to, today(tenantId)));
    }

    public byte[] generateVat201(TenantId tenantId, LocalDate from, LocalDate to) {
        TenantDetails tenant = resolveTenant(tenantId);
        var vat = accountingService.getVat201(tenantId, from, to);
        return render(tenantId, tenant, AccountingReportModel.vat201(vat, tenant.companyName(), tenant.vatNumber(), today(tenantId)));
    }

    public byte[] generateArAging(TenantId tenantId) {
        TenantDetails tenant = resolveTenant(tenantId);
        var aging = accountingService.getArAging(tenantId);
        return render(tenantId, tenant, AccountingReportModel.arAging(aging, tenant.companyName(), today(tenantId)));
    }

    private byte[] render(TenantId tenantId, TenantDetails tenant, AccountingReportModel doc) {
        byte[] pdf = renderer.pdf("accounting-report", Map.of("doc", doc, "brand", brandingProvider.forTenant(tenant, tenantId)));
        log.info("Generated {} PDF tenant={} bytes={}", doc.kind(), tenantId, pdf.length);
        return pdf;
    }

    private LocalDate today(TenantId tenantId) { return acctClock.today(tenantId); }

    private TenantDetails resolveTenant(TenantId tenantId) {
        return tenantFacade.findTenantDetails(tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Tenant", tenantId.toString()));
    }
}
