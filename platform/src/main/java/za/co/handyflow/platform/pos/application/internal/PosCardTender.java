package za.co.handyflow.platform.pos.application.internal;

import za.co.handyflow.platform.pos.dto.ProcessSaleRequest;
import za.co.handyflow.platform.pos.dto.SplitPaymentLine;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * G4: reading a gift card tender out of a sale request, and rewriting the request so the code goes no further. Pure.
 * <p>
 * A till sends GIFT_CARD as the single payment method or as a split leg, with the code in the reference. Everything after this point sees an
 * ordinary VOUCHER payment whose reference is the masked card (never the code), so the stored transaction, split JSON, payment rows, receipts,
 * logs and audit rows never hold a code, and the database's allowed payment methods need no change.
 */
final class PosCardTender {

    static final String METHOD = "GIFT_CARD";

    private PosCardTender() {}

    /** One card leg as sent. {@code amount} is null for a single GIFT_CARD sale, where the card pays the whole total. */
    record Leg(String code, BigDecimal amount) {}

    static boolean usesCard(ProcessSaleRequest r) {
        if (METHOD.equals(r.paymentMethod())) return true;
        return r.splitPayments() != null && r.splitPayments().stream().anyMatch(l -> l != null && METHOD.equals(l.paymentMethod()));
    }

    static List<Leg> legs(ProcessSaleRequest r) {
        List<Leg> out = new ArrayList<>();
        if (METHOD.equals(r.paymentMethod())) out.add(new Leg(r.paymentRef(), null));
        if (r.splitPayments() != null) {
            for (SplitPaymentLine l : r.splitPayments()) if (l != null && METHOD.equals(l.paymentMethod())) out.add(new Leg(l.paymentRef(), l.amount()));
        }
        return out;
    }

    /** Null when the card tender is well formed. A split leg of GIFT_CARD only makes sense inside a SPLIT sale. */
    static String problem(ProcessSaleRequest r) {
        if (!usesCard(r)) return null;
        if (!METHOD.equals(r.paymentMethod()) && !"SPLIT".equals(r.paymentMethod())) return "A gift card can only be used in a split payment or on its own";
        for (Leg l : legs(r)) {
            if (l.code() == null || l.code().isBlank()) return "Enter the gift card code";
            if (l.amount() != null && l.amount().signum() <= 0) return "A gift card amount must be more than zero";
        }
        return null;
    }

    /** The request with every card leg rewritten as a VOUCHER leg carrying {@code maskOf(code)}, and nothing else changed. */
    static ProcessSaleRequest sanitise(ProcessSaleRequest r, Function<String, String> maskOf) {
        if (!usesCard(r)) return r;
        String method = r.paymentMethod(), ref = r.paymentRef();
        BigDecimal tendered = r.amountTendered();
        if (METHOD.equals(method)) { method = "VOUCHER"; ref = maskOf.apply(ref); tendered = null; }
        List<SplitPaymentLine> split = r.splitPayments();
        if (split != null) {
            List<SplitPaymentLine> copy = new ArrayList<>();
            for (SplitPaymentLine l : split) {
                copy.add(l != null && METHOD.equals(l.paymentMethod())
                        ? new SplitPaymentLine("VOUCHER", l.amount(), null, maskOf.apply(l.paymentRef())) : l);
            }
            split = copy;
        }
        return new ProcessSaleRequest(r.customerId(), r.customerName(), r.items(), method, tendered, ref, split,
                r.transactionDiscountPct(), r.cashSessionId(), r.notes(), r.clientTransactionId());
    }
}
