package za.co.handyflow.platform.fuel.application.internal;

import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.fuel.dto.ListSummaryDtos.DispatchSummary;
import za.co.handyflow.platform.fuel.dto.ListSummaryDtos.ReceiptSummary;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class FuelListSummaryService {

    static final ZoneId SA = ZoneId.of("Africa/Johannesburg");
    private static final Set<UUID> NONE = Set.of(new UUID(0, 0));

    private final EntityManager em;

    /** Start (inclusive) and end (exclusive) of a month in South African time. */
    static Instant[] monthRange(YearMonth month) {
        return new Instant[]{month.atDay(1).atStartOfDay(SA).toInstant(), month.plusMonths(1).atDay(1).atStartOfDay(SA).toInstant()};
    }

    /** {@code allowedTankIds} null means no depot limit. */
    @Transactional(readOnly = true)
    public DispatchSummary dispatches(TenantId tenant, YearMonth month, Set<UUID> allowedTankIds) {
        if (allowedTankIds != null && allowedTankIds.isEmpty()) return new DispatchSummary(month.toString(), 0, 0, BigDecimal.ZERO, 0);
        Instant[] r = monthRange(month);
        boolean all = allowedTankIds == null;
        Set<UUID> ids = all ? NONE : allowedTankIds;

        List<Object[]> rows = em.createQuery("""
                SELECT d.vehicleId, d.assetId, d.customerId, d.recipientName, d.litresDispensed
                FROM FuelDispatch d
                WHERE d.tenantId = :tenant AND d.deletedAt IS NULL AND d.reversedAt IS NULL
                  AND d.dispatchedAt >= :from AND d.dispatchedAt < :to AND (:all = true OR d.tankId IN :ids)
                """, Object[].class)
                .setParameter("tenant", tenant).setParameter("from", r[0]).setParameter("to", r[1]).setParameter("all", all).setParameter("ids", ids)
                .getResultList();
        BigDecimal litres = BigDecimal.ZERO;
        Set<String> recipients = new HashSet<>();
        for (Object[] row : rows) {
            if (row[4] != null) litres = litres.add((BigDecimal) row[4]);
            recipients.add(FuelRecipientKey.of((UUID) row[0], (UUID) row[1], (UUID) row[2], (String) row[3]));
        }
        Long reversed = em.createQuery("""
                SELECT COUNT(d) FROM FuelDispatch d
                WHERE d.tenantId = :tenant AND d.deletedAt IS NULL AND d.reversedAt IS NOT NULL
                  AND d.dispatchedAt >= :from AND d.dispatchedAt < :to AND (:all = true OR d.tankId IN :ids)
                """, Long.class)
                .setParameter("tenant", tenant).setParameter("from", r[0]).setParameter("to", r[1]).setParameter("all", all).setParameter("ids", ids)
                .getSingleResult();
        return new DispatchSummary(month.toString(), rows.size(), reversed == null ? 0 : reversed, litres, recipients.size());
    }

    /** Receipts, optionally into one tank (which must also be one the user may see). */
    @Transactional(readOnly = true)
    public ReceiptSummary receipts(TenantId tenant, UUID tankId, Set<UUID> allowedTankIds) { return receipts(tenant, tankId, null, allowedTankIds); }

    /** As above, limited to one South African month when {@code month} is given; all time when null. */
    @Transactional(readOnly = true)
    public ReceiptSummary receipts(TenantId tenant, UUID tankId, YearMonth month, Set<UUID> allowedTankIds) {
        if (allowedTankIds != null && allowedTankIds.isEmpty()) return new ReceiptSummary(0, 0, BigDecimal.ZERO, BigDecimal.ZERO);
        if (tankId != null && allowedTankIds != null && !allowedTankIds.contains(tankId)) return new ReceiptSummary(0, 0, BigDecimal.ZERO, BigDecimal.ZERO);
        boolean all = allowedTankIds == null;
        Set<UUID> ids = all ? NONE : allowedTankIds;
        boolean oneTank = tankId != null;
        UUID tank = oneTank ? tankId : new UUID(0, 0);
        boolean inMonth = month != null;
        Instant[] range = inMonth ? monthRange(month) : new Instant[]{Instant.EPOCH, Instant.EPOCH};

        Object[] live = em.createQuery("""
                SELECT COUNT(r), COALESCE(SUM(r.litresReceived), 0), COALESCE(SUM(r.totalCost), 0)
                FROM FuelReceipt r
                WHERE r.tenantId = :tenant AND r.deletedAt IS NULL AND r.reversedAt IS NULL
                  AND (:all = true OR r.tankId IN :ids) AND (:oneTank = false OR r.tankId = :tank)
                  AND (:inMonth = false OR (r.receivedAt >= :from AND r.receivedAt < :to))
                """, Object[].class)
                .setParameter("tenant", tenant).setParameter("all", all).setParameter("ids", ids).setParameter("oneTank", oneTank).setParameter("tank", tank).setParameter("inMonth", inMonth).setParameter("from", range[0]).setParameter("to", range[1])
                .getSingleResult();
        Long reversed = em.createQuery("""
                SELECT COUNT(r) FROM FuelReceipt r
                WHERE r.tenantId = :tenant AND r.deletedAt IS NULL AND r.reversedAt IS NOT NULL
                  AND (:all = true OR r.tankId IN :ids) AND (:oneTank = false OR r.tankId = :tank)
                  AND (:inMonth = false OR (r.receivedAt >= :from AND r.receivedAt < :to))
                """, Long.class)
                .setParameter("tenant", tenant).setParameter("all", all).setParameter("ids", ids).setParameter("oneTank", oneTank).setParameter("tank", tank).setParameter("inMonth", inMonth).setParameter("from", range[0]).setParameter("to", range[1])
                .getSingleResult();
        return new ReceiptSummary((Long) live[0], reversed == null ? 0 : reversed, toDecimal(live[1]), toDecimal(live[2]));
    }

    private static BigDecimal toDecimal(Object o) {
        return o instanceof BigDecimal b ? b : o == null ? BigDecimal.ZERO : new BigDecimal(o.toString());
    }
}
