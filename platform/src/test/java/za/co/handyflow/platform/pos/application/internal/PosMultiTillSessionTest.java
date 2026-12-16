package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import za.co.handyflow.platform.pos.domain.model.PosCashSession;
import za.co.handyflow.platform.pos.domain.model.PosTill;
import za.co.handyflow.platform.pos.domain.repository.*;
import za.co.handyflow.platform.pos.dto.CashSessionResponse;
import za.co.handyflow.platform.pos.dto.OpenCashSessionRequest;
import za.co.handyflow.platform.pos.dto.ProcessSaleRequest;
import za.co.handyflow.platform.shared.BusinessException;
import za.co.handyflow.platform.shared.TenantId;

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

/** Sessions per till (phase 1B-2b). Mocks only. With several tills off, behaviour is the old one (see the characterisation tests). */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PosMultiTillSessionTest {

    @Mock PosTransactionRepository transactionRepo;
    @Mock PosTransactionItemRepository transactionItemRepo;
    @Mock PosStockItemRepository stockItemRepo;
    @Mock PosStockMovementRepository movementRepo;
    @Mock PosCashSessionRepository cashSessionRepo;
    @Mock PosTillRepository tillRepo;
    @Mock za.co.handyflow.platform.catalogue.CatalogueFacade catalogueFacade;
    @Mock za.co.handyflow.platform.shared.VatRateProvider vatRateProvider;
    @Mock PosSettingsService posSettingsService;
    @Mock PosNumberAllocator numberAllocator;
    @Mock za.co.handyflow.platform.audittrail.application.AuditTrailFacade trail;

    @InjectMocks PosService service;

    private final TenantId tenant = TenantId.generate();
    private final UUID ann = UUID.randomUUID();
    private final UUID bob = UUID.randomUUID();
    private PosTill till1;
    private PosTill till2;

    @BeforeEach void setUp() {
        when(posSettingsService.multiTill(tenant)).thenReturn(true);
        till1 = PosTill.create(tenant, "T1", "Front");
        till2 = PosTill.create(tenant, "T2", "Back");
        when(tillRepo.findByIdAndTenantId(till1.getId(), tenant)).thenReturn(Optional.of(till1));
        when(tillRepo.findByIdAndTenantId(till2.getId(), tenant)).thenReturn(Optional.of(till2));
        when(tillRepo.findById(till1.getId())).thenReturn(Optional.of(till1));
        when(cashSessionRepo.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));
        when(cashSessionRepo.findMaxSessionSequence(tenant)).thenReturn(0);
    }

    private static ProcessSaleRequest cashSale() {
        return new ProcessSaleRequest(null, null,
                List.of(new ProcessSaleRequest.SaleLineItem(UUID.randomUUID(), "Item", BigDecimal.ONE, BigDecimal.TEN, null)),
                "CASH", BigDecimal.TEN, null, null, null, null, null);
    }

    private PosCashSession sessionOn(PosTill t, UUID opener, String name) {
        PosCashSession s = PosCashSession.open(tenant, "SES00001", opener, name, BigDecimal.TEN, null);
        s.assignTill(t.getId());
        return s;
    }

    @Test void openingNeedsAKnownActiveTill() {
        var req = new OpenCashSessionRequest(BigDecimal.TEN, null);
        assertThatThrownBy(() -> service.openCashSession(tenant, ann, "Ann", req, null)).hasMessageContaining("Choose which till");
        assertThatThrownBy(() -> service.openCashSession(tenant, ann, "Ann", req, UUID.randomUUID())).hasMessageContaining("Unknown till");
        till2.setActive(false);
        assertThatThrownBy(() -> service.openCashSession(tenant, ann, "Ann", req, till2.getId())).hasMessageContaining("retired");
        verify(cashSessionRepo, never()).saveAndFlush(any());
    }

    @Test void aSessionIsOpenedOnTheTillAndReportsIt() {
        when(cashSessionRepo.findOpenSessionOnTill(tenant, till1.getId())).thenReturn(Optional.empty());
        CashSessionResponse r = service.openCashSession(tenant, ann, "Ann", new OpenCashSessionRequest(BigDecimal.TEN, null), till1.getId());
        assertThat(r.tillId()).isEqualTo(till1.getId());
        assertThat(r.tillName()).isEqualTo("Front");
        verify(cashSessionRepo, never()).findOpenSession(any());
    }

    @Test void twoTillsCanBothBeOpenButNotTheSameTillTwice() {
        when(cashSessionRepo.findOpenSessionOnTill(tenant, till1.getId())).thenReturn(Optional.of(sessionOn(till1, ann, "Ann")));
        when(cashSessionRepo.findOpenSessionOnTill(tenant, till2.getId())).thenReturn(Optional.empty());
        var req = new OpenCashSessionRequest(BigDecimal.TEN, null);
        assertThatThrownBy(() -> service.openCashSession(tenant, bob, "Bob", req, till1.getId())).hasMessageContaining("on this till");
        assertThat(service.openCashSession(tenant, bob, "Bob", req, till2.getId()).tillId()).isEqualTo(till2.getId());
    }

    @Test void currentSessionIsLookedUpByTillAndIsEmptyWithoutOne() {
        when(cashSessionRepo.findOpenSessionOnTill(tenant, till1.getId())).thenReturn(Optional.of(sessionOn(till1, ann, "Ann")));
        assertThat(service.getOpenSession(tenant, till1.getId())).isPresent();
        assertThat(service.getOpenSession(tenant, null)).isEmpty();
        assertThat(service.getOpenSession(tenant, till2.getId())).isEmpty();
    }

    @Test void aCashSaleWithoutATillAsksForOneAndDoesNotSell() {
        assertThatThrownBy(() -> service.processSale(tenant, ann, "Ann", cashSale(), false, null))
                .isInstanceOf(BusinessException.class).hasMessageContaining("Choose which till");
        verify(transactionRepo, never()).save(any());
    }

    @Test void aCashSaleOnATillWithNoOpenSessionIsRefused() {
        when(cashSessionRepo.findOpenSessionOnTill(tenant, till2.getId())).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.processSale(tenant, ann, "Ann", cashSale(), false, till2.getId()))
                .hasMessageContaining("No open cash session");
    }

    @Test void anotherCashiersTillSessionIsRefusedUnlessAManagerSells() {
        when(cashSessionRepo.findOpenSessionOnTill(tenant, till1.getId())).thenReturn(Optional.of(sessionOn(till1, ann, "Ann")));
        assertThatThrownBy(() -> service.processSale(tenant, bob, "Bob", cashSale(), false, till1.getId()))
                .hasMessageContaining("opened by Ann");
        // A manager gets past the session rule (the sale then fails later on stock, which is not what is tested here).
        try { service.processSale(tenant, bob, "Bob", cashSale(), true, till1.getId()); } catch (RuntimeException e) {
            assertThat(e.getMessage()).doesNotContain("opened by Ann");
        }
    }

    @Test void withSeveralTillsOffTheTillIsIgnoredAndTheOldLookupIsUsed() {
        when(posSettingsService.multiTill(tenant)).thenReturn(false);
        when(cashSessionRepo.findOpenSession(tenant)).thenReturn(Optional.empty());
        when(cashSessionRepo.findMaxSessionSequence(tenant)).thenReturn(0);
        CashSessionResponse r = service.openCashSession(tenant, ann, "Ann", new OpenCashSessionRequest(BigDecimal.TEN, null), till1.getId());
        assertThat(r.tillId()).isNull();
        verify(cashSessionRepo, never()).findOpenSessionOnTill(any(), any());
        ArgumentCaptor<PosCashSession> saved = ArgumentCaptor.forClass(PosCashSession.class);
        verify(cashSessionRepo).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getTillId()).isNull();
    }

    @Test void withSeveralTillsEveryKindOfSaleBelongsToTheTillsSession() {
        PosCashSession open = sessionOn(till1, ann, "Ann");
        when(cashSessionRepo.findOpenSessionOnTill(tenant, till1.getId())).thenReturn(Optional.of(open));
        when(vatRateProvider.ratePercent()).thenReturn(new BigDecimal("15.00"));
        var card = new ProcessSaleRequest(null, null,
                List.of(new ProcessSaleRequest.SaleLineItem(null, "Item", BigDecimal.ONE, BigDecimal.TEN, null)),
                "CARD", null, "AUTH-1", null, null, null, null);
        var r = service.processSale(tenant, bob, "Bob", card, false, till1.getId());
        assertThat(r.cashSessionId()).isEqualTo(open.getId());
    }

    @Test void aCardSaleOnATillWithNoOpenSessionStillGoesThroughUnattached() {
        when(cashSessionRepo.findOpenSessionOnTill(tenant, till2.getId())).thenReturn(Optional.empty());
        when(vatRateProvider.ratePercent()).thenReturn(new BigDecimal("15.00"));
        var card = new ProcessSaleRequest(null, null,
                List.of(new ProcessSaleRequest.SaleLineItem(null, "Item", BigDecimal.ONE, BigDecimal.TEN, null)),
                "CARD", null, "AUTH-1", null, null, null, null);
        assertThat(service.processSale(tenant, bob, "Bob", card, false, till2.getId()).cashSessionId()).isNull();
    }
}
