package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import za.co.handyflow.platform.pos.domain.repository.PosTransactionRepository;
import za.co.handyflow.platform.pos.dto.ProcessSaleRequest;
import za.co.handyflow.platform.shared.BusinessException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.any;

/** G0: a business that turns the voucher restriction on cannot take a VOUCHER tender, and nothing is saved. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PosVoucherServiceTest {

    @Mock PosSettingsService posSettingsService;
    @Mock PosTransactionRepository transactionRepo;
    @InjectMocks PosService service;

    private final TenantId tenant = TenantId.generate();

    @Test void aVoucherSaleIsRefusedWhenTheSettingIsOnAndNothingIsSaved() {
        when(posSettingsService.restrictVoucherTender(tenant)).thenReturn(true);
        ProcessSaleRequest req = new ProcessSaleRequest(null, null,
                List.of(new ProcessSaleRequest.SaleLineItem(null, "Mug", BigDecimal.ONE, BigDecimal.TEN, null)),
                "VOUCHER", null, null, null, null, null, null);

        assertThatThrownBy(() -> service.processSale(tenant, UUID.randomUUID(), "Ann", req, false))
                .isInstanceOf(BusinessException.class).hasMessageContaining("voucher");
        verify(transactionRepo, never()).save(any());
    }
}
