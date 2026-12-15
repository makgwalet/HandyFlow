package za.co.handyflow.platform.pos.application.internal;

import jakarta.persistence.Version;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.dao.DataIntegrityViolationException;
import za.co.handyflow.platform.catalogue.CatalogueFacade;
import za.co.handyflow.platform.pos.domain.model.PosCashSession;
import za.co.handyflow.platform.pos.domain.model.PosStockItem;
import za.co.handyflow.platform.pos.domain.model.PosStockMovement;
import za.co.handyflow.platform.pos.domain.repository.*;
import za.co.handyflow.platform.pos.dto.CashSessionResponse;
import za.co.handyflow.platform.pos.dto.OpenCashSessionRequest;
import za.co.handyflow.platform.pos.dto.ProcessSaleRequest;
import za.co.handyflow.platform.pos.dto.TransactionResponse;
import za.co.handyflow.platform.shared.BusinessException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.VatRateProvider;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Characterisation tests for POS (phase 1A-1). They record what the code does today so that later
 * changes are deliberate. Tests named "today_..." document behaviour the audit lists as a defect;
 * when that defect is fixed, the test is changed on purpose and the finding id says why.
 * Mocks only: no Spring context and no database.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PosServiceCharacterisationTest {

    @Mock PosTransactionRepository transactionRepo;
    @Mock PosTransactionItemRepository transactionItemRepo;
    @Mock PosStockItemRepository stockItemRepo;
    @Mock PosStockMovementRepository movementRepo;
    @Mock PosCashSessionRepository cashSessionRepo;
    @Mock CatalogueFacade catalogueFacade;
    @Mock VatRateProvider vatRateProvider;

    @InjectMocks PosService service;

    private final TenantId tenant = TenantId.generate();
    private final UUID user = UUID.randomUUID();

    private static ProcessSaleRequest sale(String method, BigDecimal tendered, UUID itemId,
                                           BigDecimal qty, BigDecimal price) {
        return new ProcessSaleRequest(null, null,
                List.of(new ProcessSaleRequest.SaleLineItem(itemId, "Test item", qty, price, null)),
                method, tendered, null, null, null, null, null);
    }

    // ── Cash sessions ────────────────────────────────────────────────────────

    @Test
    void openSession_isRefusedWhileAnotherIsOpen() {
        when(cashSessionRepo.findOpenSession(tenant)).thenReturn(Optional.of(
                PosCashSession.open(tenant, "SES00001", user, "Ann", BigDecimal.TEN, null)));

        assertThatThrownBy(() -> service.openCashSession(tenant, user, "Ann",
                new OpenCashSessionRequest(BigDecimal.TEN, null)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("already open");
        verify(cashSessionRepo, never()).saveAndFlush(any());
    }

    @Test
    void openSession_numbersFromTheHighestExistingNumber() {
        when(cashSessionRepo.findOpenSession(tenant)).thenReturn(Optional.empty());
        when(cashSessionRepo.findMaxSessionSequence(tenant)).thenReturn(6);
        when(cashSessionRepo.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));

        CashSessionResponse r = service.openCashSession(tenant, user, "Ann",
                new OpenCashSessionRequest(new BigDecimal("500.00"), null));

        assertThat(r.sessionNumber()).isEqualTo("SES00007");
        assertThat(r.status()).isEqualTo("OPEN");
    }

    @Test
    void openSession_lostRace_isReportedAsBusinessErrorNotServerError() {
        when(cashSessionRepo.findOpenSession(tenant)).thenReturn(Optional.empty());
        when(cashSessionRepo.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("uq_pos_sessions_one_open"));

        assertThatThrownBy(() -> service.openCashSession(tenant, user, "Ann",
                new OpenCashSessionRequest(BigDecimal.TEN, null)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("already open");
    }

    // ── Sales ────────────────────────────────────────────────────────────────

    @Test
    void cashSale_isRefusedWithoutAnOpenSession() {
        when(cashSessionRepo.findOpenSession(tenant)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.processSale(tenant, user, "Ann",
                sale("CASH", new BigDecimal("500"), null, BigDecimal.ONE, new BigDecimal("100"))))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("No open cash session");
        verify(transactionRepo, never()).save(any());
    }

    @Test
    void sale_isRefusedWhenStockIsInsufficient_andNothingIsSaved() {
        UUID itemId = UUID.randomUUID();
        when(stockItemRepo.findByTenantIdAndCatalogueItemId(tenant, itemId)).thenReturn(Optional.of(
                PosStockItem.create(tenant, itemId, new BigDecimal("2"), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.TEN, null)));

        assertThatThrownBy(() -> service.processSale(tenant, user, "Ann",
                sale("CARD", null, itemId, new BigDecimal("5"), new BigDecimal("100"))))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Insufficient stock")
                .hasMessageContaining("Available: 2");
        verify(transactionRepo, never()).save(any());
        verify(movementRepo, never()).save(any());
    }

    @Test
    void sale_deductsStockAndWritesOneSaleMovement() {
        UUID itemId = UUID.randomUUID();
        PosStockItem stock = PosStockItem.create(tenant, itemId, new BigDecimal("10"),
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.TEN, null);
        when(stockItemRepo.findByTenantIdAndCatalogueItemId(tenant, itemId)).thenReturn(Optional.of(stock));
        when(vatRateProvider.ratePercent()).thenReturn(new BigDecimal("15.00"));

        service.processSale(tenant, user, "Ann", sale("CARD", null, itemId, new BigDecimal("2"), new BigDecimal("100.00")));

        assertThat(stock.getQtyOnHand()).isEqualByComparingTo("8");
        ArgumentCaptor<PosStockMovement> m = ArgumentCaptor.forClass(PosStockMovement.class);
        verify(movementRepo).save(m.capture());
        assertThat(m.getValue().getMovementType()).isEqualTo("SALE");
        assertThat(m.getValue().getQtyChange()).isEqualByComparingTo("-2");
        assertThat(m.getValue().getQtyBefore()).isEqualByComparingTo("10");
        assertThat(m.getValue().getQtyAfter()).isEqualByComparingTo("8");
    }

    @Test
    void sale_addsVatOnTopOfTheUnitPrice() {
        when(vatRateProvider.ratePercent()).thenReturn(new BigDecimal("15.00"));

        TransactionResponse r = service.processSale(tenant, user, "Ann",
                sale("CARD", null, null, new BigDecimal("2"), new BigDecimal("100.00")));

        assertThat(r.totalAmount()).isEqualByComparingTo("230.00"); // 200 + 15% VAT; see open decision OD-02
    }

    @Test
    void today_F01_priceSentByTheScreenIsUsedAsIs() {
        when(vatRateProvider.ratePercent()).thenReturn(new BigDecimal("15.00"));

        TransactionResponse r = service.processSale(tenant, user, "Ann",
                sale("CARD", null, null, BigDecimal.ONE, new BigDecimal("1.00")));

        assertThat(r.totalAmount()).isEqualByComparingTo("1.15"); // F-01: no catalogue price check
    }

    @Test
    void today_F05_cardSaleIsNotAttachedToAnyCashSession() {
        when(vatRateProvider.ratePercent()).thenReturn(new BigDecimal("15.00"));

        TransactionResponse r = service.processSale(tenant, user, "Ann",
                sale("CARD", null, null, BigDecimal.ONE, new BigDecimal("100.00")));

        assertThat(r.cashSessionId()).isNull();
        verify(cashSessionRepo, never()).findOpenSession(any());
    }

    // ── Structure ────────────────────────────────────────────────────────────

    @Test
    void stockItem_carriesAnOptimisticLockVersion() throws Exception {
        assertThat(PosStockItem.class.getDeclaredField("version").isAnnotationPresent(Version.class)).isTrue();
    }
}
