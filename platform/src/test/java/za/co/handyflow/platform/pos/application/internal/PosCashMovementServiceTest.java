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
import za.co.handyflow.platform.pos.domain.model.PosCashMovement;
import za.co.handyflow.platform.pos.domain.model.PosCashSession;
import za.co.handyflow.platform.pos.domain.repository.*;
import za.co.handyflow.platform.pos.dto.CashMovementResponse;
import za.co.handyflow.platform.pos.dto.CreateCashMovementRequest;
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

/** Cash drops, paid-outs and paid-ins (phase 2B): off by default, open sessions only, never edited, and they move expected cash. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PosCashMovementServiceTest {

    @Mock PosTransactionRepository transactionRepo;
    @Mock PosCashSessionRepository cashSessionRepo;
    @Mock PosCashMovementRepository cashMovementRepo;
    @Mock PosSettingsService posSettingsService;
    @Mock za.co.handyflow.platform.audittrail.application.AuditTrailFacade trail;
    @InjectMocks PosService service;

    private final TenantId tenant = TenantId.generate();
    private final UUID user = UUID.randomUUID();
    private PosCashSession session;

    private static BigDecimal d(String s) { return new BigDecimal(s); }

    @BeforeEach
    void openSession() {
        session = PosCashSession.open(tenant, "SES00009", user, "Ann", d("200.00"), null);
        when(cashSessionRepo.findByIdAndTenantId(session.getId(), tenant)).thenReturn(Optional.of(session));
        when(cashSessionRepo.findByIdAndTenantIdForUpdate(session.getId(), tenant)).thenReturn(Optional.of(session));
        when(posSettingsService.cashMovements(tenant)).thenReturn(true);
        when(transactionRepo.sumCashSalesBySession(session.getId())).thenReturn(d("500.00"));
        when(cashMovementRepo.netBySession(tenant, session.getId())).thenReturn(BigDecimal.ZERO);
        when(cashMovementRepo.save(any())).thenAnswer(i -> i.getArgument(0));
    }

    private CreateCashMovementRequest req(String type, String amount, String reason, String key) {
        return new CreateCashMovementRequest(type, amount == null ? null : d(amount), reason, key);
    }

    @Test
    void aDropIsRecordedWithWhoDidItAndAudited() {
        CashMovementResponse r = service.recordCashMovement(tenant, session.getId(), user, "Ann", req("DROP", "300", null, null));

        assertThat(r.type()).isEqualTo("DROP");
        assertThat(r.amount()).isEqualByComparingTo("300.00");
        ArgumentCaptor<PosCashMovement> saved = ArgumentCaptor.forClass(PosCashMovement.class);
        verify(cashMovementRepo).save(saved.capture());
        assertThat(saved.getValue().getCreatedByName()).isEqualTo("Ann");
        assertThat(saved.getValue().getSessionId()).isEqualTo(session.getId());
    }

    @Test
    void nothingIsRecordedWhenTheBusinessHasNotSwitchedItOn() {
        when(posSettingsService.cashMovements(tenant)).thenReturn(false);
        assertThatThrownBy(() -> service.recordCashMovement(tenant, session.getId(), user, "Ann", req("DROP", "10", null, null)))
                .isInstanceOf(BusinessException.class).hasMessageContaining("not switched on");
        verify(cashMovementRepo, never()).save(any());
    }

    @Test
    void aClosedSessionTakesNoMovements() {
        session.close(user, "Ann", d("700.00"), d("500.00"), d("500.00"), 3, null);
        assertThatThrownBy(() -> service.recordCashMovement(tenant, session.getId(), user, "Ann", req("DROP", "10", null, null)))
                .isInstanceOf(BusinessException.class).hasMessageContaining("open session");
        verify(cashMovementRepo, never()).save(any());
    }

    @Test
    void cashCannotLeaveAnEmptierDrawerThanItHolds() {
        // opening 200 + cash sales 500 = 700 in the drawer
        service.recordCashMovement(tenant, session.getId(), user, "Ann", req("DROP", "700", null, null));
        assertThatThrownBy(() -> service.recordCashMovement(tenant, session.getId(), user, "Ann", req("DROP", "700.01", null, null)))
                .isInstanceOf(BusinessException.class).hasMessageContaining("not that much cash");
    }

    @Test
    void earlierMovementsCountTowardsWhatIsLeftInTheDrawer() {
        when(cashMovementRepo.netBySession(tenant, session.getId())).thenReturn(d("-650.00"));   // 50 left
        assertThatThrownBy(() -> service.recordCashMovement(tenant, session.getId(), user, "Ann", req("PAID_OUT", "60", "cleaner", null)))
                .isInstanceOf(BusinessException.class);
        service.recordCashMovement(tenant, session.getId(), user, "Ann", req("PAID_OUT", "50", "cleaner", null));
        service.recordCashMovement(tenant, session.getId(), user, "Ann", req("PAID_IN", "1000", null, null));   // paid-in has no ceiling
    }

    @Test
    void badInputIsRefusedInPlainWordsAndNothingIsSaved() {
        assertThatThrownBy(() -> service.recordCashMovement(tenant, session.getId(), user, "Ann", req("PAID_OUT", "10", null, null)))
                .isInstanceOf(BusinessException.class).hasMessageContaining("paid out for");
        assertThatThrownBy(() -> service.recordCashMovement(tenant, session.getId(), user, "Ann", req("DROP", "0", null, null)))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.recordCashMovement(tenant, session.getId(), user, "Ann", req("LOSS", "5", null, null)))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.recordCashMovement(tenant, session.getId(), user, "Ann", req("DROP", "5", null, "k".repeat(65))))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.recordCashMovement(tenant, session.getId(), user, "Ann", null)).isInstanceOf(BusinessException.class);
        verify(cashMovementRepo, never()).save(any());
    }

    @Test
    void theSameClientKeyRecordsOnce() {
        PosCashMovement first = PosCashMovement.create(tenant, session.getId(), null, "DROP", d("100.00"), null, "key-1", user, "Ann");
        when(cashMovementRepo.findByKey(tenant, session.getId(), "key-1")).thenReturn(Optional.of(first));

        CashMovementResponse r = service.recordCashMovement(tenant, session.getId(), user, "Ann", req("DROP", "100", null, "key-1"));

        assertThat(r.id()).isEqualTo(first.getId());
        verify(cashMovementRepo, never()).save(any());
    }

    @Test
    void movementsComeOffExpectedCashWhenTheSessionIsClosed() {
        when(cashMovementRepo.netBySession(tenant, session.getId())).thenReturn(d("-300.00"));
        when(cashSessionRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        when(transactionRepo.sumTotalSalesBySession(session.getId())).thenReturn(d("500.00"));
        when(transactionRepo.countBySession(session.getId())).thenReturn(3);

        service.closeCashSession(tenant, session.getId(), user, "Ann",
                new za.co.handyflow.platform.pos.dto.CloseCashSessionRequest(d("400.00"), null));

        assertThat(session.getExpectedCash()).isEqualByComparingTo("200.00");        // 500 sales less 300 dropped
        assertThat(session.getCashVariance()).isEqualByComparingTo("0.00");          // 400 counted = 200 float + 200 expected
    }

    @Test
    void listingReturnsTheSessionsMovementsAndRefusesAnotherBusinessesSession() {
        PosCashMovement m = PosCashMovement.create(tenant, session.getId(), null, "DROP", d("100.00"), null, null, user, "Ann");
        when(cashMovementRepo.findBySession(tenant, session.getId())).thenReturn(List.of(m));
        assertThat(service.getCashMovements(tenant, session.getId())).hasSize(1);
        assertThatThrownBy(() -> service.getCashMovements(TenantId.generate(), session.getId()))
                .isInstanceOf(za.co.handyflow.platform.shared.NotFoundException.class);
    }
}
