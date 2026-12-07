package za.co.handyflow.platform.fuel.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.fuel.domain.model.FuelSettings;
import za.co.handyflow.platform.fuel.domain.repository.FuelSettingsRepository;
import za.co.handyflow.platform.fuel.dto.DipToleranceDtos.Setting;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;

/** The company's dip tolerance and SMS limit. Nothing is built in: with none set, every shortfall alerts as it always did. */
@Service
@RequiredArgsConstructor
public class FuelDipToleranceService {

    private final FuelSettingsRepository settings;

    @Transactional(readOnly = true)
    public Setting get(TenantId tenant) {
        return settings.findByTenant(tenant).map(FuelDipToleranceService::view).orElse(new Setting(null, null, null, null));
    }

    @Transactional
    public Setting save(TenantId tenant, BigDecimal tolLitres, BigDecimal tolPct, BigDecimal smsLitres, BigDecimal smsPct) {
        FuelSettings s = settings.findByTenant(tenant).orElseGet(() -> FuelSettings.forTenant(tenant));
        s.updateDipTolerance(tolLitres, tolPct, smsLitres, smsPct);
        return view(settings.save(s));
    }

    private static Setting view(FuelSettings s) {
        return new Setting(s.getDipToleranceLitres(), s.getDipTolerancePct(), s.getDipSmsLitres(), s.getDipSmsPct());
    }
}
