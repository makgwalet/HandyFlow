package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import za.co.handyflow.platform.pos.domain.model.*;
import za.co.handyflow.platform.pos.domain.repository.*;
import za.co.handyflow.platform.pos.dto.*;
import za.co.handyflow.platform.shared.NotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * POS tenant isolation (phase 1A-11).
 * <ul>
 *   <li>Source scan: no unscoped lookups in POS code, and repository methods that do not take a tenant are a short,
 *       named list. A new one fails this test until someone decides it is safe.</li>
 *   <li>Service: every method that takes an id from the caller finds it through a tenant-scoped lookup, so another
 *       tenant's id answers "not found" and writes nothing.</li>
 * </ul>
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PosTenantIsolationTest {

    // ── Source scan ──────────────────────────────────────────────────────────

    private static final Path POS = Path.of("src/main/java/za/co/handyflow/platform/pos");
    private static final Pattern UNSCOPED = Pattern.compile(
            "\\.(findById|deleteById|getReferenceById|getById|findAllById)\\(|\\.(findAll|deleteAll)\\(\\s*\\)");

    @Test
    void noUnscopedRepositoryLookupsInPosCode() throws IOException {
        List<String> found = new ArrayList<>();
        try (Stream<Path> files = Files.walk(POS)) {
            for (Path p : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                String[] lines = Files.readString(p).split("\n");
                for (int i = 0; i < lines.length; i++) {
                    String line = lines[i].trim();
                    if (line.startsWith("//") || line.startsWith("*")) continue;
                    if (UNSCOPED.matcher(line).find()) found.add(POS.relativize(p) + ":" + (i + 1) + "  " + line);
                }
            }
        }
        assertThat(found).as("unscoped repository calls (use findByIdAndTenantId)").isEmpty();
    }

    /** Repository methods without a tenant argument: lookups by a parent row the caller has already loaded through a tenant-scoped finder. */
    private static final Set<String> BY_PARENT_OR_SESSION = Set.of(
            "findByPurchaseOrderId", "findByAdjustmentId", "findByStockItemIdOrderByCreatedAtDesc", "findByTransactionId",
            "sumCashSalesBySession", "sumCashSalesInclRefundedBySession", "findSplitSalesBySession", "sumCashRefundsBySession",
            "sumTotalSalesBySession", "sumTotalSalesInclRefundedBySession", "sumVatInclRefundedBySession",
            "sumRefundTotalBySession", "sumRefundVatBySession", "sumVatBySession", "countBySession");

    @Test
    void everyRepositoryMethodTakesATenantOrIsOnTheNamedList() {
        List<Class<?>> repos = List.of(PosCashSessionRepository.class, PosPurchaseOrderItemRepository.class,
                PosPurchaseOrderRepository.class, PosSettingsRepository.class, PosStockAdjustmentItemRepository.class,
                PosStockAdjustmentRepository.class, PosStockItemRepository.class, PosStockMovementRepository.class,
                PosTransactionItemRepository.class, PosTransactionRepository.class);
        List<String> loose = new ArrayList<>();
        for (Class<?> repo : repos) {
            for (Method m : repo.getDeclaredMethods()) {
                boolean tenant = Arrays.stream(m.getParameterTypes()).anyMatch(t -> t == TenantId.class);
                if (!tenant && !BY_PARENT_OR_SESSION.contains(m.getName())) loose.add(repo.getSimpleName() + "." + m.getName());
            }
        }
        assertThat(loose).as("repository methods with no tenant argument that are not on the reviewed list").isEmpty();
    }

    // ── Service: another tenant's id is "not found" and writes nothing ───────

    @Mock PosTransactionRepository transactionRepo;
    @Mock PosTransactionItemRepository transactionItemRepo;
    @Mock PosStockItemRepository stockItemRepo;
    @Mock PosStockMovementRepository movementRepo;
    @Mock PosCashSessionRepository cashSessionRepo;
    @Mock PosStockAdjustmentRepository adjustmentRepo;
    @Mock PosPurchaseOrderRepository purchaseOrderRepo;
    @Mock PosSettingsService posSettingsService;
    @Mock PosNumberAllocator numberAllocator;
    @Mock za.co.handyflow.platform.audittrail.application.AuditTrailFacade trail;
    @InjectMocks PosService service;

    private final TenantId owner = TenantId.generate();
    private final TenantId intruder = TenantId.generate();
    private final UUID id = UUID.randomUUID();
    private final UUID user = UUID.randomUUID();

    private void ownerOwnsEverything() {
        when(transactionRepo.findByIdAndTenantId(id, owner)).thenReturn(Optional.of(mock(PosTransaction.class)));
        when(transactionRepo.findByIdAndTenantIdForUpdate(id, owner)).thenReturn(Optional.of(mock(PosTransaction.class)));
        when(cashSessionRepo.findByIdAndTenantId(id, owner)).thenReturn(Optional.of(mock(PosCashSession.class)));
        when(cashSessionRepo.findByIdAndTenantIdForUpdate(id, owner)).thenReturn(Optional.of(mock(PosCashSession.class)));
        when(stockItemRepo.findByIdAndTenantId(id, owner)).thenReturn(Optional.of(mock(PosStockItem.class)));
        when(adjustmentRepo.findByIdAndTenantId(id, owner)).thenReturn(Optional.of(mock(PosStockAdjustment.class)));
        when(purchaseOrderRepo.findByIdAndTenantId(id, owner)).thenReturn(Optional.of(mock(PosPurchaseOrder.class)));
    }

    private void assertNotFoundAndNothingWritten(org.assertj.core.api.ThrowableAssert.ThrowingCallable call) {
        assertThatThrownBy(call).isInstanceOf(NotFoundException.class);
        verify(transactionRepo, never()).save(any());
        verify(stockItemRepo, never()).save(any());
        verify(movementRepo, never()).save(any());
        verify(cashSessionRepo, never()).save(any());
    }

    @Test void getTransaction()       { ownerOwnsEverything(); assertNotFoundAndNothingWritten(() -> service.getTransaction(intruder, id)); }
    @Test void getReceipt()           { ownerOwnsEverything(); assertNotFoundAndNothingWritten(() -> service.getReceipt(intruder, id)); }
    @Test void voidTransaction()      { ownerOwnsEverything(); assertNotFoundAndNothingWritten(() -> service.voidTransaction(intruder, id, new VoidTransactionRequest("x"), user)); }
    @Test void processRefund()        { ownerOwnsEverything(); assertNotFoundAndNothingWritten(() -> service.processRefund(intruder, id, user, "Ann",
            new ProcessRefundRequest(List.of(), null, "x", null))); }
    @Test void closeCashSession()     { ownerOwnsEverything(); assertNotFoundAndNothingWritten(() -> service.closeCashSession(intruder, id, user, "Ann",
            new CloseCashSessionRequest(java.math.BigDecimal.ONE, null))); }
    @Test void getZReport()           { ownerOwnsEverything(); assertNotFoundAndNothingWritten(() -> service.getZReport(intruder, id)); }
    @Test void repostSessionJournal() { ownerOwnsEverything(); assertNotFoundAndNothingWritten(() -> service.repostSessionJournal(intruder, id)); }
    @Test void updateStockItem()      { ownerOwnsEverything(); assertNotFoundAndNothingWritten(() -> service.updateStockItem(intruder, id,
            new UpdateStockItemRequest(null, null, null, null))); }
    @Test void getStockMovements()    { ownerOwnsEverything(); assertNotFoundAndNothingWritten(() -> service.getStockMovements(intruder, id)); }
    @Test void applyAdjustment()      { ownerOwnsEverything(); assertNotFoundAndNothingWritten(() -> service.applyAdjustment(intruder, id, user)); }
    @Test void receiveStock()         { ownerOwnsEverything(); assertNotFoundAndNothingWritten(() -> service.receiveStock(intruder, id,
            new ReceiveStockRequest(List.of()), user)); }
}
