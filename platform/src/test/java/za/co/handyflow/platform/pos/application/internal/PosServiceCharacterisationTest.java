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
import za.co.handyflow.platform.catalogue.CatalogueItemSummary;
import za.co.handyflow.platform.pos.domain.model.PosCashSession;
import za.co.handyflow.platform.pos.domain.model.PosStockItem;
import za.co.handyflow.platform.pos.domain.model.PosStockMovement;
import za.co.handyflow.platform.pos.domain.repository.*;
import za.co.handyflow.platform.pos.dto.CashSessionResponse;
import za.co.handyflow.platform.pos.dto.CloseCashSessionRequest;
import za.co.handyflow.platform.pos.domain.model.PosTransaction;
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
    @Mock PosSettingsService posSettingsService;
    @Mock PosNumberAllocator numberAllocator;
    @Mock za.co.handyflow.platform.audittrail.application.AuditTrailFacade trail;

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

    /** POS-2: a new business cannot sell until an administrator confirms the setup checklist. */
    @Test
    void sale_isRefusedWhileSetupIsNotConfirmed() {
        when(posSettingsService.setupPending(tenant)).thenReturn(true);

        assertThatThrownBy(() -> service.processSale(tenant, user, "Ann",
                sale("CARD", null, null, BigDecimal.ONE, new BigDecimal("100"))))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("setup is not finished");
        verify(transactionRepo, never()).save(any());
    }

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

    // ── Price control (phase 1A-2) ───────────────────────────────────────────

    private static CatalogueItemSummary catalogueItem(UUID id, String price) {
        return new CatalogueItemSummary(id, "Widget", null, null, new BigDecimal(price), new BigDecimal("15.00"),
                null, null, null, null, null, false);
    }

    @Test
    void priceControl_off_cashierMaySellAtAnyPrice() {
        when(vatRateProvider.ratePercent()).thenReturn(new BigDecimal("15.00"));
        when(posSettingsService.priceControl(tenant)).thenReturn(PosSettingsService.PriceControl.OFF);

        TransactionResponse r = service.processSale(tenant, user, "Ann",
                sale("CARD", null, null, BigDecimal.ONE, new BigDecimal("1.00")), false);

        assertThat(r.totalAmount()).isEqualByComparingTo("1.15");
    }

    @Test
    void priceControl_on_cashierCannotChangeTheCataloguePrice() {
        UUID itemId = UUID.randomUUID();
        when(posSettingsService.priceControl(tenant)).thenReturn(new PosSettingsService.PriceControl(true, BigDecimal.ZERO));
        when(catalogueFacade.findItemById(tenant, itemId)).thenReturn(Optional.of(catalogueItem(itemId, "100.00")));

        assertThatThrownBy(() -> service.processSale(tenant, user, "Ann",
                sale("CARD", null, itemId, BigDecimal.ONE, new BigDecimal("1.00")), false))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("must be 100.00");
        verify(transactionRepo, never()).save(any());
    }

    @Test
    void priceControl_on_supervisorMaySellAtAnotherPrice() {
        when(vatRateProvider.ratePercent()).thenReturn(new BigDecimal("15.00"));
        when(posSettingsService.priceControl(tenant)).thenReturn(new PosSettingsService.PriceControl(true, BigDecimal.ZERO));

        TransactionResponse r = service.processSale(tenant, user, "Sam",
                sale("CARD", null, null, BigDecimal.ONE, new BigDecimal("1.00")), true);

        assertThat(r.totalAmount()).isEqualByComparingTo("1.15");
    }

    @Test
    void priceControl_on_cashierMaySellAtCataloguePriceWithinTheDiscountLimit() {
        UUID itemId = UUID.randomUUID();
        when(vatRateProvider.ratePercent()).thenReturn(new BigDecimal("15.00"));
        when(posSettingsService.priceControl(tenant)).thenReturn(new PosSettingsService.PriceControl(true, new BigDecimal("5.00")));
        when(catalogueFacade.findItemById(tenant, itemId)).thenReturn(Optional.of(catalogueItem(itemId, "100.00")));
        ProcessSaleRequest req = new ProcessSaleRequest(null, null,
                List.of(new ProcessSaleRequest.SaleLineItem(itemId, "Widget", BigDecimal.ONE, new BigDecimal("100.00"), new BigDecimal("5.00"))),
                "CARD", null, null, null, null, null, null);

        TransactionResponse r = service.processSale(tenant, user, "Ann", req, false);

        assertThat(r.totalAmount()).isEqualByComparingTo("109.25"); // 100 - 5% = 95, plus 15% VAT
    }

    @Test
    void existingEntryPoint_behavesAsBefore_evenWhenPriceControlIsOn() {
        when(vatRateProvider.ratePercent()).thenReturn(new BigDecimal("15.00"));
        when(posSettingsService.priceControl(tenant)).thenReturn(new PosSettingsService.PriceControl(true, BigDecimal.ZERO));

        TransactionResponse r = service.processSale(tenant, user, "Ann",
                sale("CARD", null, null, BigDecimal.ONE, new BigDecimal("1.00")));

        assertThat(r.totalAmount()).isEqualByComparingTo("1.15");
    }

    @Test
    void saleNumber_comesFromTheAtomicAllocator() {
        when(vatRateProvider.ratePercent()).thenReturn(new BigDecimal("15.00"));
        when(transactionRepo.findMaxTransactionSequence(tenant)).thenReturn(41);
        when(numberAllocator.next(tenant, 41)).thenReturn(42);

        TransactionResponse r = service.processSale(tenant, user, "Ann",
                sale("CARD", null, null, BigDecimal.ONE, new BigDecimal("10.00")));

        assertThat(r.transactionNumber()).isEqualTo("POS-000042");
    }

    // ── Accurate cash-up (phase 1A-5) ────────────────────────────────────────

    private PosCashSession openSession() {
        PosCashSession open = PosCashSession.open(tenant, "SES00001", user, "Ann", new BigDecimal("500.00"), null);
        when(cashSessionRepo.findOpenSession(tenant)).thenReturn(Optional.of(open));
        return open;
    }

    @Test
    void accurateCashUp_off_cardSaleStaysOutOfTheSession() {
        when(vatRateProvider.ratePercent()).thenReturn(new BigDecimal("15.00"));
        openSession();

        TransactionResponse r = service.processSale(tenant, user, "Ann",
                sale("CARD", null, null, BigDecimal.ONE, new BigDecimal("100.00")));

        assertThat(r.cashSessionId()).isNull();
    }

    @Test
    void accurateCashUp_on_cardAndEftSalesJoinTheOpenSession() {
        when(vatRateProvider.ratePercent()).thenReturn(new BigDecimal("15.00"));
        when(posSettingsService.accurateCashUp(tenant)).thenReturn(true);
        PosCashSession open = openSession();

        assertThat(service.processSale(tenant, user, "Ann", sale("CARD", null, null, BigDecimal.ONE, TEN)).cashSessionId())
                .isEqualTo(open.getId());
        assertThat(service.processSale(tenant, user, "Ann", sale("EFT", null, null, BigDecimal.ONE, TEN)).cashSessionId())
                .isEqualTo(open.getId());
    }

    @Test
    void accurateCashUp_on_cardSaleIsNotBlockedWhenNoSessionIsOpen() {
        when(vatRateProvider.ratePercent()).thenReturn(new BigDecimal("15.00"));
        when(posSettingsService.accurateCashUp(tenant)).thenReturn(true);
        when(cashSessionRepo.findOpenSession(tenant)).thenReturn(Optional.empty());

        TransactionResponse r = service.processSale(tenant, user, "Ann", sale("CARD", null, null, BigDecimal.ONE, TEN));

        assertThat(r.cashSessionId()).isNull();
    }

    @Test
    void accurateCashUp_on_accountSaleNeverJoinsASession() {
        when(vatRateProvider.ratePercent()).thenReturn(new BigDecimal("15.00"));
        when(posSettingsService.accurateCashUp(tenant)).thenReturn(true);
        openSession();

        TransactionResponse r = service.processSale(tenant, user, "Ann", sale("ACCOUNT", null, null, BigDecimal.ONE, TEN));

        assertThat(r.cashSessionId()).isNull();
    }

    private PosCashSession closeSetup(boolean accurate) {
        PosCashSession open = PosCashSession.open(tenant, "SES00001", user, "Ann", new BigDecimal("500.00"), null);
        when(cashSessionRepo.findByIdAndTenantId(open.getId(), tenant)).thenReturn(Optional.of(open));
        when(cashSessionRepo.findByIdAndTenantIdForUpdate(open.getId(), tenant)).thenReturn(Optional.of(open));
        when(posSettingsService.accurateCashUp(tenant)).thenReturn(accurate);
        when(transactionRepo.sumTotalSalesBySession(open.getId())).thenReturn(BigDecimal.ZERO);
        return open;
    }

    @Test
    void closeSession_off_usesTheOldExpectedCash() {
        PosCashSession open = closeSetup(false);
        when(transactionRepo.sumCashSalesBySession(open.getId())).thenReturn(new BigDecimal("300.00"));

        CashSessionResponse r = service.closeCashSession(tenant, open.getId(), user, "Ann",
                new CloseCashSessionRequest(new BigDecimal("800.00"), null));

        assertThat(r.expectedCash()).isEqualByComparingTo("300.00");
        verify(transactionRepo, never()).sumCashRefundsBySession(any());
    }

    /** POS-1 (B13): a shift is closed by the person who opened it, or by a manager. */
    @Test
    void closeSession_isForTheOpenerOrAManager() {
        PosCashSession open = closeSetup(false);
        UUID someoneElse = UUID.randomUUID();
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.closeCashSession(tenant, open.getId(), someoneElse, "Bob",
                new CloseCashSessionRequest(new BigDecimal("500.00"), null), false))
                .isInstanceOf(za.co.handyflow.platform.shared.BusinessException.class);
        verify(cashSessionRepo, never()).save(any());
        CashSessionResponse r = service.closeCashSession(tenant, open.getId(), someoneElse, "Boss",
                new CloseCashSessionRequest(new BigDecimal("500.00"), null), true);
        assertThat(r).isNotNull();
    }

    @Test
    void closeSession_on_countsSplitCashAndDeductsCashRefunds() {
        PosCashSession open = closeSetup(true);
        UUID id = open.getId();
        PosTransaction split = org.mockito.Mockito.mock(PosTransaction.class);
        when(split.getSplitPaymentsJson()).thenReturn("[]");
        when(transactionRepo.sumCashSalesInclRefundedBySession(id)).thenReturn(new BigDecimal("300.00"));
        when(transactionRepo.findSplitSalesBySession(id)).thenReturn(List.of(split));
        when(transactionRepo.sumCashRefundsBySession(id)).thenReturn(new BigDecimal("115.00"));

        CashSessionResponse r = service.closeCashSession(tenant, id, user, "Ann",
                new CloseCashSessionRequest(new BigDecimal("685.00"), null));

        // the mock object mapper reads "[]" as no legs; the cash-leg arithmetic itself is covered in PosCashUpRulesTest
        assertThat(r.expectedCash()).isEqualByComparingTo("185.00"); // 300 + 0 - 115
        assertThat(r.cashVariance()).isEqualByComparingTo("0");       // 685 - (500 + 185)
    }

    private static final BigDecimal TEN = BigDecimal.TEN;

    // ── Structure ────────────────────────────────────────────────────────────

    @Test
    void stockItem_carriesAnOptimisticLockVersion() throws Exception {
        assertThat(PosStockItem.class.getDeclaredField("version").isAnnotationPresent(Version.class)).isTrue();
    }

    // ── O1: a sale sent twice under the till's own id is saved once ──────────

    @Test
    void aSaleSentAgainUnderTheSameClientIdReturnsTheFirstSaleAndMakesNothing() {
        PosTransaction first = PosTransaction.create(tenant, "POS-000042", null, null, "CASH", new BigDecimal("50"), null, null, UUID.randomUUID(), user, "Ann", null);
        first.tagClientTransactionId("3f2b8c1e-5d44-4a7e-9a10-0c1d2e3f4a5b");
        when(transactionRepo.findByClientTransactionId(tenant, "3f2b8c1e-5d44-4a7e-9a10-0c1d2e3f4a5b")).thenReturn(Optional.of(first));
        ProcessSaleRequest again = new ProcessSaleRequest(null, null,
                List.of(new ProcessSaleRequest.SaleLineItem(UUID.randomUUID(), "Test item", BigDecimal.ONE, BigDecimal.TEN, null)),
                "CASH", BigDecimal.TEN, null, null, null, null, null, " 3f2b8c1e-5d44-4a7e-9a10-0c1d2e3f4a5b ");

        TransactionResponse out = service.processSale(tenant, user, "Ann", again, true, null);

        assertThat(out.transactionNumber()).isEqualTo("POS-000042");
        verify(transactionRepo, never()).save(any());
    }

    @Test
    void aMalformedClientIdIsRefusedBeforeAnythingIsSaved() {
        ProcessSaleRequest bad = new ProcessSaleRequest(null, null,
                List.of(new ProcessSaleRequest.SaleLineItem(UUID.randomUUID(), "Test item", BigDecimal.ONE, BigDecimal.TEN, null)),
                "CASH", BigDecimal.TEN, null, null, null, null, null, "no good!");
        assertThatThrownBy(() -> service.processSale(tenant, user, "Ann", bad, true, null))
                .isInstanceOf(BusinessException.class).hasMessageContaining("8 to 64");
        verify(transactionRepo, never()).save(any());
    }
}
