package za.co.handyflow.platform.insurancebrokerage.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.insurancebrokerage.domain.rules.InsBrokRules;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** Per-company settings for the brokerage. Today only the VAT rate charged on commission invoices; zero until set. */
@Service
@RequiredArgsConstructor
public class InsBrokSettingsService {

    private final JdbcTemplate jdbc;

    @Transactional(readOnly = true)
    public BigDecimal vatRatePct(TenantId tenantId) {
        List<BigDecimal> rows = jdbc.queryForList(
                "SELECT vat_rate_pct FROM insbrok_settings WHERE tenant_id = ?", BigDecimal.class, tenantId.getValue());
        return rows.isEmpty() ? BigDecimal.ZERO : rows.get(0);
    }

    @Transactional
    public BigDecimal updateVatRate(TenantId tenantId, BigDecimal ratePct, UUID userId) {
        InsBrokRules.requireVatRate(ratePct);
        jdbc.update("INSERT INTO insbrok_settings (tenant_id, vat_rate_pct, updated_by, updated_at) VALUES (?, ?, ?, now()) "
                + "ON CONFLICT (tenant_id) DO UPDATE SET vat_rate_pct = EXCLUDED.vat_rate_pct, "
                + "updated_by = EXCLUDED.updated_by, updated_at = now()", tenantId.getValue(), ratePct, userId);
        return ratePct;
    }
}
