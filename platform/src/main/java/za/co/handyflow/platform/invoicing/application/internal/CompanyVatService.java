package za.co.handyflow.platform.invoicing.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.identity.TenantDetails;
import za.co.handyflow.platform.identity.TenantFacade;
import za.co.handyflow.platform.invoicing.dto.VatForAllModules;
import za.co.handyflow.platform.shared.CompanyVat;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.InvoiceVat;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Answers every module's question about a company's VAT, from the one dated setting in {@link VatSettingService}. A company is switched over by its own administrator; until then the
 * other modules bill as before. The switch holds no VAT status: it only says that the setting counts everywhere.
 */
@Service
@RequiredArgsConstructor
public class CompanyVatService implements CompanyVat {

    private final VatSettingService settings;
    private final TenantFacade tenants;
    private final AuditTrailFacade trail;
    private final JdbcTemplate jdbc;

    @Override
    @Transactional(readOnly = true)
    public Status at(TenantId company, LocalDate day) {
        if (!on(company)) return Status.OFF;
        var t = settings.treatment(company, day);
        // Without a setting on that day Invoicing takes "registered at the platform rate". That is a guess, and here it could add VAT for a company that was not registered.
        if (!t.configured()) throw new HandyFlowException("The company's VAT setting does not reach back to " + day + ". Choose a later invoice date.", HttpStatus.CONFLICT, "VAT_NOT_KNOWN");
        return new Status(true, t.registered(), t.ratePercent(), t.registered() ? vatNumber(company) : null);
    }

    @Transactional(readOnly = true)
    public VatForAllModules overview(TenantId company, LocalDate day, InvoiceVat rules) {
        boolean on = on(company);
        var t = settings.treatment(company, day);
        boolean registered = on && t.configured() && t.registered();
        return new VatForAllModules(on, registered, registered ? t.ratePercent() : BigDecimal.ZERO, settings.treatment(company, null).configured(), rules.open().stream().map(Enum::name).toList());
    }

    /** Switching on needs a VAT status that somebody set and that has started. Switching off touches no invoice. */
    @Transactional
    public void change(TenantId company, boolean on, UUID by) {
        if (on && !settings.treatment(company, null).configured())
            throw new HandyFlowException("First save whether the company is registered for VAT, from today.", HttpStatus.CONFLICT, "VAT_STATUS_NOT_SET");
        boolean was = on(company);
        if (was == on) return;
        jdbc.update("INSERT INTO invoicing_vat_switch (tenant_id, all_modules, changed_by, changed_at) VALUES (?, ?, ?, now()) "
                + "ON CONFLICT (tenant_id) DO UPDATE SET all_modules = EXCLUDED.all_modules, changed_by = EXCLUDED.changed_by, changed_at = now()", company.getValue(), on, by);
        trail.record(company, "VAT_ALL_MODULES_CHANGED", "VAT_SETTING", company.getValue(), Map.of("allModules", was), Map.of("allModules", on));
    }

    private boolean on(TenantId company) {
        List<Boolean> v = jdbc.queryForList("SELECT all_modules FROM invoicing_vat_switch WHERE tenant_id = ?", Boolean.class, company.getValue());
        return !v.isEmpty() && v.get(0);
    }

    private String vatNumber(TenantId company) {
        return tenants.findTenantDetails(company).map(TenantDetails::vatNumber).filter(n -> !n.isBlank()).orElse(null);
    }
}
