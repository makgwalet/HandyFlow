package za.co.handyflow.platform.pos.application.internal;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.pos.application.internal.PosOfflineSyncRules.Outcome;
import za.co.handyflow.platform.pos.application.internal.PosOfflineSyncRules.Verdict;
import za.co.handyflow.platform.pos.domain.model.PosOfflineDevice;
import za.co.handyflow.platform.pos.domain.model.PosOfflineLogEntry;
import za.co.handyflow.platform.pos.domain.repository.PosOfflineDeviceRepository;
import za.co.handyflow.platform.pos.domain.repository.PosOfflineLogRepository;
import za.co.handyflow.platform.pos.domain.repository.PosTransactionRepository;
import za.co.handyflow.platform.pos.dto.CashSessionResponse;
import za.co.handyflow.platform.pos.dto.PosOfflineDtos.*;
import za.co.handyflow.platform.pos.dto.ProcessSaleRequest;
import za.co.handyflow.platform.pos.dto.StockItemResponse;
import za.co.handyflow.platform.pos.dto.TransactionResponse;
import za.co.handyflow.platform.shared.BusinessException;
import za.co.handyflow.platform.shared.NotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Takes the sales an offline till uploaded (O4). Each sale is judged on its own and answered on its own; one bad sale never loses the batch.
 *
 * <p>This method is deliberately not one transaction. A sale that is accepted is saved by the ordinary sale route in its own transaction;
 * the log row is written afterwards in another, so a sale the till refused cannot take the log with it, and the log can never say a sale was
 * saved when it was not. A sale the server cannot save is never discarded: it is kept in the log, with its items and prices, for a manager.
 *
 * <p>Known limits (see POS_OFFLINE_UPDATE_2026-12-17.md): the saved sale carries the time it arrived; the device's own sale time is kept in the log.
 * A sale whose stock is short is still saved (it happened); stock goes below zero and a note is left for the person who controls stock (O7).
 */
@Service
@RequiredArgsConstructor
public class PosOfflineSyncService {

    private static final Logger LOG = LoggerFactory.getLogger(PosOfflineSyncService.class);
    /** A technical cap on one upload, so a request stays a sensible size. The desktop app sends one sale at a time. */
    static final int MAX_BATCH = 200;

    private final PosOfflineService offline;
    private final PosOfflineDeviceRepository devices;
    private final PosOfflineLogRepository log;
    private final PosTransactionRepository transactions;
    private final PosService pos;
    private final AuditTrailFacade trail;
    private final ObjectMapper objectMapper;

    /** POS-7 (B12): optional, so hand-built tests keep the old constructor. Null means secrets are not checked. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private PosDeviceSecrets deviceSecrets;

    /** Without a secret to check (in-process callers and tests). The web endpoint always uses the overload below. */
    public SyncResponse sync(TenantId tenantId, UUID userId, String staffName, SyncRequest req) {
        return sync(tenantId, userId, staffName, req, null, false);
    }

    public SyncResponse sync(TenantId tenantId, UUID userId, String staffName, SyncRequest req, String deviceSecret) {
        return sync(tenantId, userId, staffName, req, deviceSecret, true);
    }

    private SyncResponse sync(TenantId tenantId, UUID userId, String staffName, SyncRequest req, String deviceSecret, boolean checkSecret) {
        if (req == null || req.sales() == null || req.sales().isEmpty()) throw new BusinessException("There are no sales to receive.");
        if (req.sales().size() > MAX_BATCH) throw new BusinessException("Send at most " + MAX_BATCH + " sales at a time.");

        var settings = offline.settings(tenantId);
        String deviceKey = PosOfflineRules.normaliseDeviceId(req.clientDeviceId());
        PosOfflineDevice device = deviceKey == null ? null : devices.findByTenantIdAndClientDeviceId(tenantId, deviceKey).orElse(null);
        boolean secretOk = !checkSecret || device == null || deviceSecrets == null || deviceSecrets.accepts(tenantId, device.getId(), deviceSecret);
        if (!secretOk) LOG.warn("[POS] Offline upload for till {} refused: the till's secret was missing or wrong (tenant {})", deviceKey, tenantId);
        boolean usable = settings.ready() && device != null && !device.isRevoked() && secretOk;

        Map<UUID, BigDecimal> prices = usable ? currentPrices(tenantId) : Map.of();
        Optional<CashSessionResponse> openShift = usable ? pos.getOpenSession(tenantId, device.getTillId()) : Optional.empty();

        List<SyncResult> results = new ArrayList<>();
        for (SyncSale sale : req.sales()) {
            results.add(one(tenantId, userId, staffName, settings, device, usable, prices, openShift, sale));
        }
        if (usable) {
            device.touchSync(Instant.now());
            devices.save(device);
        }
        return new SyncResponse(results);
    }

    private SyncResult one(TenantId tenantId, UUID userId, String staffName, SettingsView settings, PosOfflineDevice device, boolean usable,
                           Map<UUID, BigDecimal> prices, Optional<CashSessionResponse> openShift, SyncSale sale) {
        Instant now = Instant.now();
        String key = sale.clientTransactionId() == null ? null : sale.clientTransactionId().trim();
        UUID deviceId = device == null ? null : device.getId();

        // Is this sale already known? (Only looked up for a sale id that is well formed.)
        SyncResult original = null;
        if (usable && key != null && PosSaleRules.clientTransactionIdProblem(key) == null) {
            original = original(tenantId, key);
        }

        List<PosOfflineSyncRules.Line> lines = new ArrayList<>();
        if (sale.items() != null) {
            for (SyncLine l : sale.items()) {
                BigDecimal current = l.catalogueItemId() == null ? null : prices.get(l.catalogueItemId());
                lines.add(new PosOfflineSyncRules.Line(l.catalogueItemId(), l.qty(), l.unitPrice(), l.discountPct(), current, current != null));
            }
        }
        boolean shiftMismatch = sale.cashSessionId() != null && openShift.map(s -> !sale.cashSessionId().equals(s.id())).orElse(true);

        var facts = new PosOfflineSyncRules.Facts(settings.ready(), device != null, device != null && device.isRevoked(), original != null,
                key, sale.paymentMethod(), sale.customerId() != null, sale.hasSplit(), lines, settings.maxSaleValue(),
                settings.priceTolerancePct(), settings.maxClockSkewMinutes(), sale.soldAt(), now, shiftMismatch);
        Verdict verdict = PosOfflineSyncRules.judge(facts);

        if (verdict.outcome() == Outcome.DUPLICATE) {
            record(tenantId, deviceId, key, "DUPLICATE", verdict.reason(), original == null ? null : original.saleId(), sale, null);
            return new SyncResult(key, "DUPLICATE", original != null && original.reason() != null ? original.reason() : verdict.reason(),
                    original == null ? null : original.saleId(), original == null ? null : original.transactionNumber());
        }

        if (verdict.outcome() == Outcome.ACCEPTED) {
            try {
                List<String> shortages = new ArrayList<>();
                TransactionResponse done = pos.processOfflineSale(tenantId, userId, staffName, saleRequest(sale, key, device),
                        device.getTillId(), shortages);
                UUID saleId = done.id();
                String stockNote = shortages.isEmpty() ? null : String.join("; ", shortages);
                if (!record(tenantId, deviceId, key, "ACCEPTED", null, saleId, sale, null, stockNote)) {
                    return new SyncResult(key, "DUPLICATE", "This sale was already received.", saleId, done.transactionNumber());
                }
                return new SyncResult(key, "ACCEPTED", stockNote == null ? null : "Saved, but stock was short and has gone below zero. " + stockNote,
                        saleId, done.transactionNumber());
            } catch (BusinessException e) {
                verdict = Verdict.of(Outcome.EXCEPTION, e.getMessage());
            } catch (RuntimeException e) {
                LOG.warn("Offline sale {} could not be saved: {}", key, e.toString());
                verdict = Verdict.of(Outcome.EXCEPTION, "The server could not save this sale. A manager must look at it.");
            }
        }

        String result = verdict.outcome().name();
        String payload = payload(sale);
        if (!record(tenantId, deviceId, key, result, verdict.reason(), null, sale, payload)) {
            return new SyncResult(key, "DUPLICATE", "This sale was already received.", null, null);
        }
        return new SyncResult(key, result, verdict.reason(), null, null);
    }

    /** The answer given before for this sale id: the saved sale, or the waiting exception. Null when the id is new. */
    private SyncResult original(TenantId tenantId, String key) {
        var sale = transactions.findByClientTransactionId(tenantId, key).orElse(null);
        if (sale != null) return new SyncResult(key, "ACCEPTED", null, sale.getId(), sale.getTransactionNumber());
        var live = log.findLive(tenantId, key);
        if (live.isEmpty()) return null;
        var e = live.get(0);
        return new SyncResult(key, e.getResult(), e.getReason(), e.getSaleId(), null);
    }

    /** Writes the log row. False when a row for this sale id already exists (another request got there first). */
    private boolean record(TenantId tenantId, UUID deviceId, String key, String result, String reason, UUID saleId, SyncSale sale, String payload) {
        return record(tenantId, deviceId, key, result, reason, saleId, sale, payload, null);
    }

    private boolean record(TenantId tenantId, UUID deviceId, String key, String result, String reason, UUID saleId, SyncSale sale, String payload, String stockNote) {
        try {
            log.saveAndFlush(PosOfflineLogEntry.of(tenantId, deviceId, key, result, reason, saleId, limit(sale.localNumber(), 30), sale.soldAt(), payload)
                    .withStockNote(stockNote));
            return true;
        } catch (DataIntegrityViolationException e) {
            return false;
        }
    }

    private static ProcessSaleRequest saleRequest(SyncSale s, String key, PosOfflineDevice device) {
        List<ProcessSaleRequest.SaleLineItem> items = s.items().stream()
                .map(l -> new ProcessSaleRequest.SaleLineItem(l.catalogueItemId(), l.itemName(), l.qty(), l.unitPrice(), l.discountPct()))
                .toList();
        String note = "Offline sale " + limit(s.localNumber(), 30) + " on till " + device.getCode() + (s.soldAt() == null ? "" : ", made " + s.soldAt());
        return new ProcessSaleRequest(null, null, items, "CASH", s.amountTendered(), null, null, s.transactionDiscountPct(), null, note, key);
    }

    /** What is kept of a sale that was not saved: the items, prices and cash. Never a payment reference, a card, a customer or a split. */
    private String payload(SyncSale s) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("localNumber", limit(s.localNumber(), 30));
        m.put("soldAt", s.soldAt() == null ? null : s.soldAt().toString());
        m.put("paymentMethod", s.paymentMethod());
        m.put("amountTendered", s.amountTendered());
        m.put("cashSessionId", s.cashSessionId() == null ? null : s.cashSessionId().toString());
        List<Map<String, Object>> items = new ArrayList<>();
        if (s.items() != null) {
            for (SyncLine l : s.items()) {
                Map<String, Object> i = new LinkedHashMap<>();
                i.put("catalogueItemId", l.catalogueItemId() == null ? null : l.catalogueItemId().toString());
                i.put("itemName", limit(l.itemName(), 100));
                i.put("qty", l.qty()); i.put("unitPrice", l.unitPrice()); i.put("discountPct", l.discountPct());
                items.add(i);
            }
        }
        m.put("items", items);
        try { return objectMapper.writeValueAsString(m); } catch (JsonProcessingException e) { return null; }
    }

    private Map<UUID, BigDecimal> currentPrices(TenantId tenantId) {
        var page = pos.getStockItems(tenantId, PageRequest.of(0, PosOfflineSnapshotRules.MAX_ITEMS + 1));
        Map<UUID, BigDecimal> m = new HashMap<>();
        for (StockItemResponse s : page.getContent()) {
            if (PosOfflineSnapshotRules.sellable(s.catalogueItemId(), s.sellingPrice())) m.put(s.catalogueItemId(), s.sellingPrice());
        }
        return m;
    }

    /** Sales waiting for a manager, and sales that were refused, newest first. */
    public List<ExceptionRow> exceptions(TenantId tenantId) {
        return log.findOpen(tenantId, PageRequest.of(0, 200)).stream()
                .map(e -> new ExceptionRow(e.getId(), e.getClientTransactionId(), e.getResult(), e.getReason(), e.getLocalNumber(), e.getSoldAt(),
                        e.getReceivedAt(), e.getDeviceId(), e.getPayload(), e.getStockNote(), e.getSaleId()))
                .toList();
    }

    /**
     * Records that a manager has dealt with an exception, a refusal or a stock note (for example by keying the sale in by hand, or correcting stock). This does not make a sale or
     * touch stock or cash: posting a held sale is a separate step ({@link #post}). Needs a note. A decision is made once.
     */
    public void dismiss(TenantId tenantId, UUID id, String note, UUID by) {
        PosOfflineLogEntry e = log.findByIdAndTenantId(id, tenantId).orElseThrow(() -> new NotFoundException("Not found"));
        boolean stockNoteOnly = "ACCEPTED".equals(e.getResult()) && e.getStockNote() != null;
        if (!"EXCEPTION".equals(e.getResult()) && !"REJECTED".equals(e.getResult()) && !stockNoteOnly) throw new BusinessException("Only an exception, a refused sale or a stock note can be dismissed.");
        if (e.isDecided()) throw new BusinessException("This has already been dealt with.");
        String n = note == null ? "" : note.trim();
        if (n.isEmpty() || n.length() > 300) throw new BusinessException("Say what was done, in up to 300 characters.");
        e.dismiss(n, by);
        log.save(e);
        trail.record(tenantId, "POS_OFFLINE_EXCEPTION_DISMISSED", "POS_OFFLINE_LOG", e.getId(),
                Map.of("result", e.getResult()), Map.of("note", n, "clientTransactionId", String.valueOf(e.getClientTransactionId())));
    }

    /**
     * Posts a held sale as the till made it (O9): cash, the till's own prices and quantities, in the till's open shift, under the sale's own id
     * (so it can never be made twice). A manager decides this on purpose; it does not widen any control: price control is not overridden, the
     * shift must be open, and anything the ordinary sale route refuses is shown to the manager in words and the sale stays held.
     * If stock is short the sale is still saved (it happened) and the shortage is returned and kept as a stock note.
     */
    public PostResult post(TenantId tenantId, UUID id, String note, UUID by, String staffName) {
        PosOfflineLogEntry e = log.findByIdAndTenantId(id, tenantId).orElseThrow(() -> new NotFoundException("Not found"));
        if (!"EXCEPTION".equals(e.getResult())) throw new BusinessException("Only a held sale can be posted.");
        if (e.isDecided()) throw new BusinessException("This has already been dealt with.");
        String n = note == null ? "" : note.trim();
        if (n.isEmpty() || n.length() > 300) throw new BusinessException("Say why it is being posted, in up to 300 characters.");
        PosOfflineDevice device = e.getDeviceId() == null ? null : devices.findByIdAndTenantId(e.getDeviceId(), tenantId).orElse(null);
        if (device == null) throw new BusinessException("The till this sale came from is not known, so it cannot be posted.");
        if (device.isRevoked()) throw new BusinessException("The till this sale came from has been stopped, so its sales cannot be posted.");
        String key = e.getClientTransactionId();
        if (key == null || PosSaleRules.clientTransactionIdProblem(key) != null) throw new BusinessException("This sale has no valid id, so it cannot be posted. Enter it by hand.");
        if (transactions.findByClientTransactionId(tenantId, key).isPresent()) throw new BusinessException("A sale with this id has already been saved.");

        ProcessSaleRequest req = PosOfflinePostRules.rebuild(objectMapper, e.getPayload(), key, e.getLocalNumber());
        List<String> shortages = new ArrayList<>();
        TransactionResponse done = pos.processOfflineSale(tenantId, by, staffName, req, device.getTillId(), shortages);
        String stockNote = shortages.isEmpty() ? null : String.join("; ", shortages);
        e.post(done.id(), stockNote, n, by);
        log.save(e);
        trail.record(tenantId, "POS_OFFLINE_EXCEPTION_POSTED", "POS_OFFLINE_LOG", e.getId(),
                Map.of("result", e.getResult()), Map.of("note", n, "saleId", String.valueOf(done.id()), "clientTransactionId", key));
        return new PostResult(done.id(), done.transactionNumber(), stockNote);
    }

    private static String limit(String s, int n) { return s == null ? null : (s.length() > n ? s.substring(0, n) : s); }
}
