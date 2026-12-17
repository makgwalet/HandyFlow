package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import za.co.handyflow.platform.pos.dto.PosOfflineDtos.SettingsView;
import za.co.handyflow.platform.pos.dto.StockItemResponse;
import za.co.handyflow.platform.shared.BusinessException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PosOfflineSnapshotServiceTest {

    @Mock PosOfflineService offline;
    @Mock PosService pos;
    @InjectMocks PosOfflineSnapshotService service;

    private final TenantId tenant = TenantId.generate();
    private final UUID a = UUID.randomUUID(), b = UUID.randomUUID();

    private static StockItemResponse stock(UUID cat, String name, String price, String qty) {
        return new StockItemResponse(UUID.randomUUID(), cat, name, "SKU-" + name, "600" + name, new BigDecimal(qty), BigDecimal.ZERO, new BigDecimal(qty),
                null, null, null, price == null ? null : new BigDecimal(price), null, false, null);
    }

    private void ready(boolean on) {
        when(offline.settings(tenant)).thenReturn(new SettingsView(on, on, new BigDecimal("500"), new BigDecimal("2000"), 20, 48, null, null));
    }

    private void stockIs(List<StockItemResponse> rows) {
        when(pos.getStockItems(any(), any(Pageable.class))).thenReturn(new PageImpl<>(rows));
        when(pos.pricesIncludeVatFor(tenant)).thenReturn(true);
        when(pos.vatInfoFor(any(), any())).thenReturn(new PosService.VatInfo(new BigDecimal("15.00"), "STANDARD"));
    }

    @BeforeEach void setUp() { ready(true); }

    @Test void refusedWhenOfflineIsNotSwitchedOnAndNothingIsRead() {
        ready(false);
        assertThatThrownBy(() -> service.snapshot(tenant, null)).isInstanceOf(BusinessException.class).hasMessageContaining("not switched on");
        verify(pos, never()).getStockItems(any(), any());
    }

    @Test void sellableItemsComeWithTheServersVatAndUnsellableOnesAreCountedNotSent() {
        stockIs(List.of(stock(a, "Mug", "50.00", "7"), stock(null, "Loose", "5.00", "1"), stock(b, "Free", null, "1"), stock(b, "Zero", "0", "1")));
        var s = service.snapshot(tenant, null);
        assertThat(s.items()).hasSize(1);
        assertThat(s.items().get(0).vatRate()).isEqualByComparingTo("15.00");
        assertThat(s.items().get(0).taxClass()).isEqualTo("STANDARD");
        assertThat(s.items().get(0).qtyOnHand()).isEqualByComparingTo("7");
        assertThat(s.skipped()).isEqualTo(3);
        assertThat(s.pricesIncludeVat()).isTrue();
        assertThat(s.maxSnapshotAgeHours()).isEqualTo(48);
        assertThat(s.unchanged()).isFalse();
        assertThat(s.version()).hasSize(16);
    }

    @Test void sendsNoItemsWhenTheTillAlreadyHoldsTheCurrentVersion() {
        stockIs(List.of(stock(a, "Mug", "50.00", "7")));
        String v = service.snapshot(tenant, null).version();
        var again = service.snapshot(tenant, v);
        assertThat(again.unchanged()).isTrue();
        assertThat(again.items()).isEmpty();
        assertThat(again.itemCount()).isEqualTo(1);
    }

    @Test void aSaleThatOnlyChangesStockDoesNotChangeTheVersionButAPriceChangeDoes() {
        stockIs(List.of(stock(a, "Mug", "50.00", "7")));
        String v1 = service.snapshot(tenant, null).version();
        stockIs(List.of(stock(a, "Mug", "50.00", "6")));
        assertThat(service.snapshot(tenant, null).version()).isEqualTo(v1);
        stockIs(List.of(stock(a, "Mug", "55.00", "6")));
        assertThat(service.snapshot(tenant, null).version()).isNotEqualTo(v1);
    }

    @Test void tooManyItemsIsRefusedNotCut() {
        List<StockItemResponse> many = new ArrayList<>();
        for (int i = 0; i <= PosOfflineSnapshotRules.MAX_ITEMS; i++) many.add(stock(UUID.randomUUID(), "I" + i, "1.00", "1"));
        stockIs(many);
        assertThatThrownBy(() -> service.snapshot(tenant, null)).hasMessageContaining("too many");
    }
}
