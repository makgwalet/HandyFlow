package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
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

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PosOfflineServiceTest {

    @Mock PosOfflineSettingsRepository settingsRepo;
    @Mock PosOfflineDeviceRepository deviceRepo;
    @Mock PosTillRepository tillRepo;
    @Mock AuditTrailFacade trail;
    @InjectMocks PosOfflineService service;

    private final TenantId tenant = TenantId.generate();
    private final UUID user = UUID.randomUUID();
    private static final String DEVICE = "till-0123456789abcdef";

    @BeforeEach void setUp() {
        when(settingsRepo.findOne(tenant)).thenReturn(Optional.empty());
        when(deviceRepo.saveAndFlush(any(PosOfflineDevice.class))).thenAnswer(i -> i.getArgument(0));
    }

    @Test void withNoRowOfflineIsOffAndNotReady() {
        var s = service.settings(tenant);
        assertThat(s.enabled()).isFalse();
        assertThat(s.ready()).isFalse();
        assertThat(s.maxSaleValue()).isNull();
    }

    @Test void switchingOnWithoutEveryLimitIsRefusedAndNothingIsSaved() {
        assertThatThrownBy(() -> service.saveSettings(tenant, new SaveSettings(true, new BigDecimal("500"), null, 20, 48, null, null), user))
                .isInstanceOf(BusinessException.class);
        verify(settingsRepo, never()).save(any());
        verify(trail, never()).record(any(), anyString(), anyString(), any(), any(), any());
    }

    @Test void aCompleteSettingIsSavedAuditedAndReady() {
        var s = service.saveSettings(tenant, new SaveSettings(true, new BigDecimal("500"), new BigDecimal("2000"), 20, 48, null, null), user);
        assertThat(s.ready()).isTrue();
        verify(settingsRepo).save(any(PosOfflineSettings.class));
        verify(trail).record(eq(tenant), eq("POS_OFFLINE_SETTINGS_CHANGED"), eq("POS_SETTINGS"), any(), any(), any());
    }

    @Test void registerStoresAnUpperCasedCodeAndAuditsIt() {
        var d = service.register(tenant, new RegisterDevice(DEVICE, "ab1", " Front till ", null), user);
        assertThat(d.code()).isEqualTo("AB1");
        assertThat(d.name()).isEqualTo("Front till");
        assertThat(d.revoked()).isFalse();
        verify(trail).record(eq(tenant), eq("POS_OFFLINE_DEVICE_REGISTERED"), eq("POS_OFFLINE_DEVICE"), any(), any(), any());
    }

    @Test void registerRefusesBadInputTwiceRegisteredAndSharedCodes() {
        assertThatThrownBy(() -> service.register(tenant, new RegisterDevice("x", "AB1", "n", null), user)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.register(tenant, new RegisterDevice(DEVICE, "A", "n", null), user)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.register(tenant, new RegisterDevice(DEVICE, "AB1", " ", null), user)).isInstanceOf(BusinessException.class);
        when(deviceRepo.findByTenantIdAndClientDeviceId(tenant, DEVICE)).thenReturn(Optional.of(PosOfflineDevice.register(tenant, DEVICE, "ZZ", "n", null, user)));
        assertThatThrownBy(() -> service.register(tenant, new RegisterDevice(DEVICE, "AB1", "n", null), user)).hasMessageContaining("already registered");
        when(deviceRepo.findByTenantIdAndClientDeviceId(tenant, DEVICE)).thenReturn(Optional.empty());
        when(deviceRepo.codeExists(tenant, "AB1")).thenReturn(true);
        assertThatThrownBy(() -> service.register(tenant, new RegisterDevice(DEVICE, "ab1", "n", null), user)).hasMessageContaining("Each till needs its own");
        verify(deviceRepo, never()).saveAndFlush(any());
    }

    @Test void registerRefusesAnUnknownTill() {
        UUID till = UUID.randomUUID();
        when(tillRepo.findByIdAndTenantId(till, tenant)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.register(tenant, new RegisterDevice(DEVICE, "AB1", "n", till), user)).isInstanceOf(NotFoundException.class);
    }

    @Test void revokeNeedsAReasonAndWorksOnce() {
        var dev = PosOfflineDevice.register(tenant, DEVICE, "AB1", "n", null, user);
        when(deviceRepo.findByIdAndTenantId(dev.getId(), tenant)).thenReturn(Optional.of(dev));
        assertThatThrownBy(() -> service.revoke(tenant, dev.getId(), new RevokeDevice(" "), user)).isInstanceOf(BusinessException.class);
        assertThat(dev.isRevoked()).isFalse();
        var r = service.revoke(tenant, dev.getId(), new RevokeDevice("Till stolen"), user);
        assertThat(r.revoked()).isTrue();
        assertThat(r.revokedReason()).isEqualTo("Till stolen");
        verify(trail).record(eq(tenant), eq("POS_OFFLINE_DEVICE_REVOKED"), eq("POS_OFFLINE_DEVICE"), any(), any(), any());
        assertThatThrownBy(() -> service.revoke(tenant, dev.getId(), new RevokeDevice("again"), user)).hasMessageContaining("already revoked");
    }

    @Test void revokeOfAnotherBusinessesTillIsNotFound() {
        UUID id = UUID.randomUUID();
        when(deviceRepo.findByIdAndTenantId(id, tenant)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.revoke(tenant, id, new RevokeDevice("x"), user)).isInstanceOf(NotFoundException.class);
    }
}
