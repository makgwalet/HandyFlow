package za.co.handyflow.platform.pos.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.pos.domain.model.PosOfflineDevice;
import za.co.handyflow.platform.pos.domain.model.PosOfflineSettings;
import za.co.handyflow.platform.pos.domain.repository.PosOfflineDeviceRepository;
import za.co.handyflow.platform.pos.domain.repository.PosOfflineSettingsRepository;
import za.co.handyflow.platform.pos.domain.repository.PosTillRepository;
import za.co.handyflow.platform.pos.dto.PosOfflineDtos.*;
import za.co.handyflow.platform.shared.BusinessException;
import za.co.handyflow.platform.shared.NotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Offline selling settings and the register of tills (O2). Off by default. Nothing here changes how a sale is made; the sync route that
 * uses these comes in O4. Every change is audited.
 */
@Service
@RequiredArgsConstructor
public class PosOfflineService {

    private final PosOfflineSettingsRepository settingsRepo;
    private final PosOfflineDeviceRepository deviceRepo;
    private final PosTillRepository tillRepo;
    private final AuditTrailFacade trail;

    @Transactional(readOnly = true)
    public SettingsView settings(TenantId tenantId) {
        return view(settingsRepo.findOne(tenantId).orElseGet(() -> PosOfflineSettings.off(tenantId)));
    }

    @Transactional
    public SettingsView saveSettings(TenantId tenantId, SaveSettings req, UUID by) {
        if (req == null) throw new BusinessException("Nothing to save.");
        String why = PosOfflineRules.settingsProblem(req.enabled(), req.maxSaleValue(), req.maxTotalValue(), req.maxSales(),
                req.maxSnapshotAgeHours(), req.priceTolerancePct(), req.maxClockSkewMinutes());
        if (why != null) throw new BusinessException(why);
        PosOfflineSettings s = settingsRepo.findOne(tenantId).orElseGet(() -> PosOfflineSettings.off(tenantId));
        Map<String, Object> before = audit(s);
        s.apply(req.enabled(), req.maxSaleValue(), req.maxTotalValue(), req.maxSales(), req.maxSnapshotAgeHours(),
                req.priceTolerancePct(), req.maxClockSkewMinutes(), by);
        settingsRepo.save(s);
        trail.record(tenantId, "POS_OFFLINE_SETTINGS_CHANGED", "POS_SETTINGS", tenantId.getValue(), before, audit(s));
        return view(s);
    }

    @Transactional(readOnly = true)
    public List<DeviceView> devices(TenantId tenantId) {
        return deviceRepo.findAllForTenant(tenantId).stream().map(PosOfflineService::map).toList();
    }

    @Transactional
    public DeviceView register(TenantId tenantId, RegisterDevice req, UUID by) {
        String deviceId = PosOfflineRules.normaliseDeviceId(req == null ? null : req.clientDeviceId());
        String code = PosOfflineRules.normaliseCode(req == null ? null : req.code());
        String name = PosOfflineRules.normaliseName(req == null ? null : req.name());
        if (deviceId == null) throw new BusinessException("Enter the till id exactly as shown in the till's Settings.");
        if (code == null) throw new BusinessException("The till code must be 2 to 8 letters or digits.");
        if (name == null) throw new BusinessException("The name must be 1 to 100 characters.");
        if (req.tillId() != null && tillRepo.findByIdAndTenantId(req.tillId(), tenantId).isEmpty()) throw new NotFoundException("Till not found");
        if (deviceRepo.findByTenantIdAndClientDeviceId(tenantId, deviceId).isPresent()) throw new BusinessException("This till is already registered.");
        if (deviceRepo.codeExists(tenantId, code)) throw new BusinessException("Another till already uses the code " + code + ". Each till needs its own.");
        PosOfflineDevice d;
        try {
            d = deviceRepo.saveAndFlush(PosOfflineDevice.register(tenantId, deviceId, code, name, req.tillId(), by));
        } catch (DataIntegrityViolationException e) {
            throw new BusinessException("This till or code is already registered.");
        }
        trail.record(tenantId, "POS_OFFLINE_DEVICE_REGISTERED", "POS_OFFLINE_DEVICE", d.getId(), null,
                Map.of("clientDeviceId", deviceId, "code", code, "name", name));
        return map(d);
    }

    /** Stops a till's uploads being accepted. Needs a reason. The register keeps the till and the reason. */
    @Transactional
    public DeviceView revoke(TenantId tenantId, UUID id, RevokeDevice req, UUID by) {
        PosOfflineDevice d = deviceRepo.findByIdAndTenantId(id, tenantId).orElseThrow(() -> new NotFoundException("Till not found"));
        if (d.isRevoked()) throw new BusinessException("This till is already revoked.");
        String reason = PosOfflineRules.normaliseReason(req == null ? null : req.reason());
        if (reason == null) throw new BusinessException("Give a reason, up to 200 characters.");
        d.revoke(reason, by);
        deviceRepo.save(d);
        trail.record(tenantId, "POS_OFFLINE_DEVICE_REVOKED", "POS_OFFLINE_DEVICE", d.getId(),
                Map.of("revoked", false), Map.of("revoked", true, "reason", reason));
        return map(d);
    }

    private static SettingsView view(PosOfflineSettings s) {
        return new SettingsView(s.isEnabled(), PosOfflineRules.ready(s.isEnabled(), s.getMaxSaleValue(), s.getMaxTotalValue(), s.getMaxSales(), s.getMaxSnapshotAgeHours()),
                s.getMaxSaleValue(), s.getMaxTotalValue(), s.getMaxSales(), s.getMaxSnapshotAgeHours(), s.getPriceTolerancePct(), s.getMaxClockSkewMinutes());
    }

    private static Map<String, Object> audit(PosOfflineSettings s) {
        Map<String, Object> m = new HashMap<>();
        m.put("enabled", s.isEnabled()); m.put("maxSaleValue", String.valueOf(s.getMaxSaleValue())); m.put("maxTotalValue", String.valueOf(s.getMaxTotalValue()));
        m.put("maxSales", String.valueOf(s.getMaxSales())); m.put("maxSnapshotAgeHours", String.valueOf(s.getMaxSnapshotAgeHours()));
        m.put("priceTolerancePct", String.valueOf(s.getPriceTolerancePct())); m.put("maxClockSkewMinutes", String.valueOf(s.getMaxClockSkewMinutes()));
        return m;
    }

    private static DeviceView map(PosOfflineDevice d) {
        return new DeviceView(d.getId(), d.getClientDeviceId(), d.getCode(), d.getName(), d.getTillId(), d.getRegisteredAt(), d.getLastSyncAt(),
                d.isRevoked(), d.getRevokedAt(), d.getRevokedReason());
    }
}
