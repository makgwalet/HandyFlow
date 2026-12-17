package za.co.handyflow.platform.pos.application.internal;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.pos.domain.model.PosOfflineDevice;
import za.co.handyflow.platform.pos.domain.model.PosOfflineLogEntry;
import za.co.handyflow.platform.pos.domain.repository.PosOfflineDeviceRepository;
import za.co.handyflow.platform.pos.domain.repository.PosOfflineLogRepository;
import za.co.handyflow.platform.pos.domain.repository.PosTransactionRepository;
import za.co.handyflow.platform.pos.dto.PosOfflineDtos.*;
import za.co.handyflow.platform.pos.dto.ProcessSaleRequest;
import za.co.handyflow.platform.pos.dto.StockItemResponse;
import za.co.handyflow.platform.pos.dto.TransactionResponse;
import za.co.handyflow.platform.shared.BusinessException;
import za.co.handyflow.platform.shared.NotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PosOfflineSyncServiceTest {

    @Mock PosOfflineService offline;
    @Mock PosOfflineDeviceRepository devices;
    @Mock PosOfflineLogRepository log;
    @Mock PosTransactionRepository transactions;
    @Mock PosService pos;
    @Mock AuditTrailFacade trail;
    @Spy ObjectMapper objectMapper = new ObjectMapper();
    @InjectMocks PosOfflineSyncService service;

    private final TenantId tenant = TenantId.generate();
    private final UUID user = UUID.randomUUID();
    private final UUID item = UUID.randomUUID();
    private static final String DEVICE = "till-0123456789abcdef";
    private PosOfflineDevice device;

    private static SettingsView ready() { return new SettingsView(true, true, new BigDecimal("500"), new BigDecimal("2000"), 20, 48, null, null); }

    @BeforeEach void setUp() {
        device = PosOfflineDevice.register(tenant, DEVICE, "AB1", "Front", null, user);
        when(offline.settings(tenant)).thenReturn(ready());
        when(devices.findByTenantIdAndClientDeviceId(tenant, DEVICE)).thenReturn(Optional.of(device));
        when(pos.getOpenSession(any(), any())).thenReturn(Optional.empty());
        when(pos.getStockItems(any(), any(Pageable.class))).thenReturn(new PageImpl<>(List.of(
                new StockItemResponse(UUID.randomUUID(), item, "Mug", "S", "6001", new BigDecimal("9"), BigDecimal.ZERO, new BigDecimal("9"),
                        null, null, null, new BigDecimal("50.00"), null, false, null))));
        when(transactions.findByClientTransactionId(any(), anyString())).thenReturn(Optional.empty());
        when(log.findLive(any(), anyString())).thenReturn(List.of());
        when(log.saveAndFlush(any(PosOfflineLogEntry.class))).thenAnswer(i -> i.getArgument(0));
    }

    private SyncSale sale(String id, String method) {
        return new SyncSale(id, "OFF-AB1-000001", Instant.parse("2026-12-17T10:00:00Z"), null, method, new BigDecimal("100.00"), null, null, false,
                List.of(new SyncLine(item, "Mug", new BigDecimal("2"), new BigDecimal("50.00"), null)));
    }

    private TransactionResponse saved(UUID id, String number) {
        TransactionResponse t = mock(TransactionResponse.class);
        when(t.id()).thenReturn(id);
        when(t.transactionNumber()).thenReturn(number);
        return t;
    }

    @Test void aCleanCashSaleIsSavedByTheOrdinarySaleRouteWithItsOwnIdAndLogged() {
        UUID saleId = UUID.randomUUID();
        when(pos.processOfflineSale(eq(tenant), eq(user), anyString(), any(ProcessSaleRequest.class), any(), any())).thenReturn(saved(saleId, "POS-000042"));
        var r = service.sync(tenant, user, "Thandi", new SyncRequest(DEVICE, List.of(sale("sale-0001-abcd", "CASH")))).results().get(0);
        assertThat(r.result()).isEqualTo("ACCEPTED");
        assertThat(r.saleId()).isEqualTo(saleId);
        assertThat(r.transactionNumber()).isEqualTo("POS-000042");
        var cap = ArgumentCaptor.forClass(ProcessSaleRequest.class);
        verify(pos).processOfflineSale(eq(tenant), eq(user), anyString(), cap.capture(), any(), any());
        assertThat(cap.getValue().paymentMethod()).isEqualTo("CASH");
        assertThat(cap.getValue().clientTransactionId()).isEqualTo("sale-0001-abcd");
        assertThat(cap.getValue().customerId()).isNull();
        var logged = ArgumentCaptor.forClass(PosOfflineLogEntry.class);
        verify(log).saveAndFlush(logged.capture());
        assertThat(logged.getValue().getResult()).isEqualTo("ACCEPTED");
        assertThat(logged.getValue().getPayload()).isNull();
        verify(devices).save(device);
        assertThat(device.getLastSyncAt()).isNotNull();
    }

    @Test @SuppressWarnings("unchecked")
    void aSaleWithShortStockIsStillSavedAndLeavesAStockNoteForWhoeverControlsStock() {
        UUID saleId = UUID.randomUUID();
        when(pos.processOfflineSale(any(), any(), any(), any(ProcessSaleRequest.class), any(), any())).thenAnswer(i -> {
            ((List<String>) i.getArgument(5)).add("Insufficient stock for 'Mug'. Available: 1, requested: 2");
            return saved(saleId, "POS-000050");
        });
        var r = service.sync(tenant, user, "T", new SyncRequest(DEVICE, List.of(sale("sale-0012-abcd", "CASH")))).results().get(0);
        assertThat(r.result()).isEqualTo("ACCEPTED");
        assertThat(r.saleId()).isEqualTo(saleId);
        assertThat(r.reason()).contains("below zero").contains("Mug");
        var logged = ArgumentCaptor.forClass(PosOfflineLogEntry.class);
        verify(log).saveAndFlush(logged.capture());
        assertThat(logged.getValue().getResult()).isEqualTo("ACCEPTED");
        assertThat(logged.getValue().getStockNote()).contains("Insufficient stock for 'Mug'");
    }

    @Test void aSaleWithPlentyOfStockLeavesNoNote() {
        when(pos.processOfflineSale(any(), any(), any(), any(ProcessSaleRequest.class), any(), any())).thenReturn(saved(UUID.randomUUID(), "POS-1"));
        var r = service.sync(tenant, user, "T", new SyncRequest(DEVICE, List.of(sale("sale-0013-abcd", "CASH")))).results().get(0);
        assertThat(r.reason()).isNull();
        var logged = ArgumentCaptor.forClass(PosOfflineLogEntry.class);
        verify(log).saveAndFlush(logged.capture());
        assertThat(logged.getValue().getStockNote()).isNull();
    }

    @Test void aStockNoteCanBeDismissedButAnAcceptedSaleWithoutOneCannot() {
        var withNote = PosOfflineLogEntry.of(tenant, null, "sale-0014-abcd", "ACCEPTED", null, UUID.randomUUID(), null, null, null).withStockNote("short");
        when(log.findByIdAndTenantId(withNote.getId(), tenant)).thenReturn(Optional.of(withNote));
        service.dismiss(tenant, withNote.getId(), "Stock counted and corrected", user);
        assertThat(withNote.isDecided()).isTrue();
    }

    @Test void anUnknownTillIsRefusedAndNothingIsSold() {
        var r = service.sync(tenant, user, "T", new SyncRequest("till-ffffffffffffffff", List.of(sale("sale-0001-abcd", "CASH")))).results().get(0);
        assertThat(r.result()).isEqualTo("REJECTED");
        verify(pos, never()).processOfflineSale(any(), any(), any(), any(), any(), any());
    }

    @Test void aRevokedTillIsRefusedAndKeptInTheQuarantineList() {
        device.revoke("stolen", user);
        var r = service.sync(tenant, user, "T", new SyncRequest(DEVICE, List.of(sale("sale-0001-abcd", "CASH")))).results().get(0);
        assertThat(r.result()).isEqualTo("REJECTED");
        var logged = ArgumentCaptor.forClass(PosOfflineLogEntry.class);
        verify(log).saveAndFlush(logged.capture());
        assertThat(logged.getValue().getResult()).isEqualTo("REJECTED");
        assertThat(logged.getValue().getPayload()).contains("Mug");
        verify(pos, never()).processOfflineSale(any(), any(), any(), any(), any(), any());
    }

    @Test void aCardSaleIsRefusedAndItsReferenceIsNeverKept() {
        var s = new SyncSale("sale-0002-abcd", "OFF-AB1-000002", Instant.parse("2026-12-17T10:00:00Z"), null, "CARD", null, null, null, false,
                List.of(new SyncLine(item, "Mug", BigDecimal.ONE, new BigDecimal("50.00"), null)));
        var r = service.sync(tenant, user, "T", new SyncRequest(DEVICE, List.of(s))).results().get(0);
        assertThat(r.result()).isEqualTo("REJECTED");
        var logged = ArgumentCaptor.forClass(PosOfflineLogEntry.class);
        verify(log).saveAndFlush(logged.capture());
        assertThat(logged.getValue().getPayload()).doesNotContain("paymentRef").doesNotContain("customer");
    }

    @Test void aSaleTheOrdinaryRouteRefusesIsHeldAsAnExceptionWithItsItemsNotLost() {
        when(pos.processOfflineSale(any(), any(), any(), any(ProcessSaleRequest.class), any(), any())).thenThrow(new BusinessException("Insufficient stock for Mug"));
        var r = service.sync(tenant, user, "T", new SyncRequest(DEVICE, List.of(sale("sale-0003-abcd", "CASH")))).results().get(0);
        assertThat(r.result()).isEqualTo("EXCEPTION");
        assertThat(r.reason()).contains("Insufficient stock");
        assertThat(r.saleId()).isNull();
        var logged = ArgumentCaptor.forClass(PosOfflineLogEntry.class);
        verify(log).saveAndFlush(logged.capture());
        assertThat(logged.getValue().getResult()).isEqualTo("EXCEPTION");
        assertThat(logged.getValue().getPayload()).contains("Mug").contains("50.00");
    }

    @Test void anUnexpectedFailureHoldsTheSaleAndDoesNotLeakTheError() {
        when(pos.processOfflineSale(any(), any(), any(), any(ProcessSaleRequest.class), any(), any())).thenThrow(new IllegalStateException("db password is hunter2"));
        var r = service.sync(tenant, user, "T", new SyncRequest(DEVICE, List.of(sale("sale-0004-abcd", "CASH")))).results().get(0);
        assertThat(r.result()).isEqualTo("EXCEPTION");
        assertThat(r.reason()).doesNotContain("hunter2");
    }

    @Test void aSaleSeenBeforeIsAnsweredWithTheOriginalAndNothingIsSoldAgain() {
        UUID saleId = UUID.randomUUID();
        var tx = mock(za.co.handyflow.platform.pos.domain.model.PosTransaction.class);
        when(tx.getId()).thenReturn(saleId);
        when(tx.getTransactionNumber()).thenReturn("POS-000007");
        when(transactions.findByClientTransactionId(tenant, "sale-0005-abcd")).thenReturn(Optional.of(tx));
        var r = service.sync(tenant, user, "T", new SyncRequest(DEVICE, List.of(sale("sale-0005-abcd", "CASH")))).results().get(0);
        assertThat(r.result()).isEqualTo("DUPLICATE");
        assertThat(r.saleId()).isEqualTo(saleId);
        assertThat(r.transactionNumber()).isEqualTo("POS-000007");
        verify(pos, never()).processOfflineSale(any(), any(), any(), any(), any(), any());
    }

    @Test void aRaceOnTheLogIsAnsweredAsADuplicate() {
        UUID saleId = UUID.randomUUID();
        when(pos.processOfflineSale(any(), any(), any(), any(ProcessSaleRequest.class), any(), any())).thenReturn(saved(saleId, "POS-1"));
        when(log.saveAndFlush(any(PosOfflineLogEntry.class))).thenThrow(new DataIntegrityViolationException("dup"));
        var r = service.sync(tenant, user, "T", new SyncRequest(DEVICE, List.of(sale("sale-0006-abcd", "CASH")))).results().get(0);
        assertThat(r.result()).isEqualTo("DUPLICATE");
        assertThat(r.saleId()).isEqualTo(saleId);
    }

    @Test void oneBadSaleDoesNotLoseTheOthersInTheSameUpload() {
        UUID saleId = UUID.randomUUID();
        when(pos.processOfflineSale(any(), any(), any(), any(ProcessSaleRequest.class), any(), any())).thenReturn(saved(saleId, "POS-9"));
        var bad = new SyncSale("x", "OFF-AB1-000009", null, null, "CASH", null, null, null, false, List.of());
        var res = service.sync(tenant, user, "T", new SyncRequest(DEVICE, List.of(bad, sale("sale-0007-abcd", "CASH")))).results();
        assertThat(res).extracting(SyncResult::result).containsExactly("REJECTED", "ACCEPTED");
        verify(log, times(2)).saveAndFlush(any(PosOfflineLogEntry.class));
    }

    @Test void offlineSwitchedOffRefusesEverything() {
        when(offline.settings(tenant)).thenReturn(new SettingsView(false, false, null, null, null, null, null, null));
        var r = service.sync(tenant, user, "T", new SyncRequest(DEVICE, List.of(sale("sale-0008-abcd", "CASH")))).results().get(0);
        assertThat(r.result()).isEqualTo("REJECTED");
        verify(pos, never()).processOfflineSale(any(), any(), any(), any(), any(), any());
    }

    @Test void anEmptyOrOversizedUploadIsRefused() {
        assertThatThrownBy(() -> service.sync(tenant, user, "T", new SyncRequest(DEVICE, List.of()))).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.sync(tenant, user, "T", null)).isInstanceOf(BusinessException.class);
        var many = java.util.Collections.nCopies(PosOfflineSyncService.MAX_BATCH + 1, sale("sale-0009-abcd", "CASH"));
        assertThatThrownBy(() -> service.sync(tenant, user, "T", new SyncRequest(DEVICE, many))).hasMessageContaining("at most");
    }

    @Test void dismissNeedsANoteWorksOnceAndOnlyOnExceptionsOrRefusals() {
        var e = PosOfflineLogEntry.of(tenant, null, "sale-0010-abcd", "EXCEPTION", "why", null, "OFF-1", null, "{}");
        when(log.findByIdAndTenantId(e.getId(), tenant)).thenReturn(Optional.of(e));
        assertThatThrownBy(() -> service.dismiss(tenant, e.getId(), " ", user)).isInstanceOf(BusinessException.class);
        service.dismiss(tenant, e.getId(), "Keyed in by hand as POS-12", user);
        assertThat(e.isDecided()).isTrue();
        verify(trail).record(eq(tenant), eq("POS_OFFLINE_EXCEPTION_DISMISSED"), eq("POS_OFFLINE_LOG"), any(), any(), any());
        assertThatThrownBy(() -> service.dismiss(tenant, e.getId(), "again", user)).hasMessageContaining("already");
        var accepted = PosOfflineLogEntry.of(tenant, null, "sale-0011-abcd", "ACCEPTED", null, UUID.randomUUID(), null, null, null);
        when(log.findByIdAndTenantId(accepted.getId(), tenant)).thenReturn(Optional.of(accepted));
        assertThatThrownBy(() -> service.dismiss(tenant, accepted.getId(), "x", user)).hasMessageContaining("Only an exception");
        UUID other = UUID.randomUUID();
        when(log.findByIdAndTenantId(other, tenant)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.dismiss(tenant, other, "x", user)).isInstanceOf(NotFoundException.class);
    }

    // ── O9: posting a held sale ─────────────────────────────────────────────

    private static final String HELD_PAYLOAD = "{\"localNumber\":\"OFF-AB1-000007\",\"paymentMethod\":\"CASH\",\"amountTendered\":100,"
            + "\"items\":[{\"catalogueItemId\":\"11111111-1111-1111-1111-111111111111\",\"itemName\":\"Mug\",\"qty\":2,\"unitPrice\":49.9,\"discountPct\":0}]}";

    private PosOfflineLogEntry held(String result, String payload) {
        var e = PosOfflineLogEntry.of(tenant, device.getId(), "sale-0020-abcd", result, "The price is not the current price.", null, "OFF-AB1-000007", null, payload);
        when(log.findByIdAndTenantId(e.getId(), tenant)).thenReturn(Optional.of(e));
        when(devices.findByIdAndTenantId(device.getId(), tenant)).thenReturn(Optional.of(device));
        when(transactions.findByClientTransactionId(tenant, "sale-0020-abcd")).thenReturn(Optional.empty());
        return e;
    }

    @Test @SuppressWarnings("unchecked")
    void postsAHeldSaleAsTheTillMadeItAndRecordsWhoDidIt() {
        var e = held("EXCEPTION", HELD_PAYLOAD); UUID saleId = UUID.randomUUID();
        when(pos.processOfflineSale(eq(tenant), eq(user), eq("Mia"), any(ProcessSaleRequest.class), any(), any())).thenAnswer(i -> {
            ((List<String>) i.getArgument(5)).add("Insufficient stock for 'Mug'. Available: 1, requested: 2");
            return saved(saleId, "POS-000077");
        });
        var r = service.post(tenant, e.getId(), "Checked with the cashier", user, "Mia");
        assertThat(r.saleId()).isEqualTo(saleId);
        assertThat(r.transactionNumber()).isEqualTo("POS-000077");
        assertThat(r.stockNote()).contains("Insufficient stock for 'Mug'");
        assertThat(e.isDecided()).isTrue();
        assertThat(e.getDecision()).isEqualTo("ACCEPTED");
        assertThat(e.getSaleId()).isEqualTo(saleId);
        assertThat(e.getDecidedBy()).isEqualTo(user);
        var cap = ArgumentCaptor.forClass(ProcessSaleRequest.class);
        verify(pos).processOfflineSale(eq(tenant), eq(user), eq("Mia"), cap.capture(), any(), any());
        assertThat(cap.getValue().clientTransactionId()).isEqualTo("sale-0020-abcd");
        assertThat(cap.getValue().paymentMethod()).isEqualTo("CASH");
        assertThat(cap.getValue().items().get(0).unitPrice()).isEqualByComparingTo("49.9");
        verify(trail).record(eq(tenant), eq("POS_OFFLINE_EXCEPTION_POSTED"), eq("POS_OFFLINE_LOG"), eq(e.getId()), any(), any());
    }

    @Test void postingNeedsANoteOfOneToThreeHundredCharacters() {
        var e = held("EXCEPTION", HELD_PAYLOAD);
        assertThatThrownBy(() -> service.post(tenant, e.getId(), "  ", user, "Mia")).isInstanceOf(BusinessException.class).hasMessageContaining("Say why");
        assertThatThrownBy(() -> service.post(tenant, e.getId(), "x".repeat(301), user, "Mia")).isInstanceOf(BusinessException.class);
        verify(pos, never()).processOfflineSale(any(), any(), any(), any(), any(), any());
    }

    @Test void onlyAHeldUndecidedSaleCanBePosted() {
        var refused = held("REJECTED", HELD_PAYLOAD);
        assertThatThrownBy(() -> service.post(tenant, refused.getId(), "ok", user, "Mia")).isInstanceOf(BusinessException.class).hasMessageContaining("Only a held sale");
        var done = held("EXCEPTION", HELD_PAYLOAD); done.dismiss("Entered by hand", user);
        assertThatThrownBy(() -> service.post(tenant, done.getId(), "ok", user, "Mia")).isInstanceOf(BusinessException.class).hasMessageContaining("already been dealt with");
        verify(pos, never()).processOfflineSale(any(), any(), any(), any(), any(), any());
    }

    @Test void aStoppedTillsSalesCannotBePosted() {
        var e = held("EXCEPTION", HELD_PAYLOAD); device.revoke("Stolen", user);
        assertThatThrownBy(() -> service.post(tenant, e.getId(), "ok", user, "Mia")).isInstanceOf(BusinessException.class).hasMessageContaining("stopped");
        verify(pos, never()).processOfflineSale(any(), any(), any(), any(), any(), any());
    }

    @Test void aSaleThatAlreadyExistsIsNotMadeAgain() {
        var e = held("EXCEPTION", HELD_PAYLOAD);
        when(transactions.findByClientTransactionId(tenant, "sale-0020-abcd")).thenReturn(Optional.of(mock(za.co.handyflow.platform.pos.domain.model.PosTransaction.class)));
        assertThatThrownBy(() -> service.post(tenant, e.getId(), "ok", user, "Mia")).isInstanceOf(BusinessException.class).hasMessageContaining("already been saved");
        verify(pos, never()).processOfflineSale(any(), any(), any(), any(), any(), any());
    }

    @Test void whenTheOrdinarySaleRouteRefusesTheSaleStaysHeldAndTheManagerIsToldWhy() {
        var e = held("EXCEPTION", HELD_PAYLOAD);
        when(pos.processOfflineSale(any(), any(), any(), any(ProcessSaleRequest.class), any(), any())).thenThrow(new BusinessException("No open shift on this till."));
        assertThatThrownBy(() -> service.post(tenant, e.getId(), "ok", user, "Mia")).isInstanceOf(BusinessException.class).hasMessage("No open shift on this till.");
        assertThat(e.isDecided()).isFalse();
        verify(log, never()).save(any(PosOfflineLogEntry.class));
    }

    @Test void aSaleWithNothingKeptCannotBePosted() {
        var e = held("EXCEPTION", null);
        assertThatThrownBy(() -> service.post(tenant, e.getId(), "ok", user, "Mia")).isInstanceOf(BusinessException.class).hasMessageContaining("Nothing was kept");
        assertThat(e.isDecided()).isFalse();
    }
}
