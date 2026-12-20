package za.co.handyflow.platform.pos.application.internal;

import za.co.handyflow.platform.pos.dto.ProcessSaleRequest;
import za.co.handyflow.platform.pos.dto.SplitPaymentLine;
import za.co.handyflow.platform.shared.BusinessException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Pure sale rules (no Spring, no database), POS audit F-01. Two groups:
 * <ul>
 *   <li>{@link #validate}: always on. Rejects only values that cannot be a real sale.</li>
 *   <li>price control: used only when a tenant turns it on, and never for supervisors.</li>
 * </ul>
 */
final class PosSaleRules {

    static final Set<String> PAYMENT_METHODS = Set.of("CASH", "CARD", "EFT", "ACCOUNT", "SPLIT", "VOUCHER");
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private PosSaleRules() {}

    /** O1: the till's own id for a sale. Null or blank means none was sent. Otherwise 8 to 64 letters, digits, dashes or underscores (a UUID fits). */
    static String clientTransactionIdProblem(String id) {
        if (id == null || id.isBlank()) return null;
        String t = id.trim();
        if (t.length() < 8 || t.length() > 64 || !t.matches("[A-Za-z0-9_-]+")) {
            return "The sale's own id must be 8 to 64 letters, digits, dashes or underscores";
        }
        return null;
    }

    /** The id to store: trimmed, or null when none was sent. */
    static String clientTransactionId(String id) { return id == null || id.isBlank() ? null : id.trim(); }

    static void validate(ProcessSaleRequest req) {
        if (req.paymentMethod() == null || !PAYMENT_METHODS.contains(req.paymentMethod())) {
            throw new BusinessException("Payment method must be one of CASH, CARD, EFT, ACCOUNT, SPLIT, VOUCHER");
        }
        for (ProcessSaleRequest.SaleLineItem line : req.items()) {
            String label = line.itemName() != null ? "'" + line.itemName() + "'" : "an item";
            if (line.qty() == null || line.qty().signum() <= 0) {
                throw new BusinessException("Quantity for " + label + " must be greater than zero");
            }
            if (line.unitPrice() == null || line.unitPrice().signum() < 0) {
                throw new BusinessException("Price for " + label + " must be zero or more");
            }
            if (!isPercent(line.discountPct())) {
                throw new BusinessException("Discount for " + label + " must be between 0 and 100 percent");
            }
        }
        if (!isPercent(req.transactionDiscountPct())) {
            throw new BusinessException("Transaction discount must be between 0 and 100 percent");
        }
        // Full card numbers are never captured or stored (decision OD-06/14).
        checkReference(req.paymentRef());
        if (req.splitPayments() != null) {
            for (var leg : req.splitPayments()) checkReference(leg == null ? null : leg.paymentRef());
        }
        String legProblem = splitProblem(req.paymentMethod(), req.splitPayments());
        if (legProblem != null) throw new BusinessException(legProblem);
    }

    /**
     * Split legs (POS-1, B3). A SPLIT sale needs at least one leg; every leg is money in (above zero) by a real way of paying, never SPLIT itself.
     * A negative leg would lower expected cash and let a cashier take the difference from the drawer. Other sales take no legs.
     * @return the first problem, or null
     */
    static String splitProblem(String paymentMethod, List<SplitPaymentLine> legs) {
        boolean has = legs != null && !legs.isEmpty();
        if (!"SPLIT".equals(paymentMethod)) return has ? "Payment legs belong only to a split payment" : null;
        if (!has) return "A split payment needs at least one payment leg";
        for (SplitPaymentLine leg : legs) {
            if (leg == null || leg.paymentMethod() == null || "SPLIT".equals(leg.paymentMethod()) || !PAYMENT_METHODS.contains(leg.paymentMethod()))
                return "Each part of a split payment must be CASH, CARD, EFT, ACCOUNT or VOUCHER";
            if (leg.amount() == null || leg.amount().signum() <= 0) return "Each part of a split payment must be more than zero";
        }
        return null;
    }

    /** A run of 13 to 19 digits, with single spaces or dashes between them, is the length of a card number. */
    private static final java.util.regex.Pattern CARD_LIKE =
            java.util.regex.Pattern.compile("(?<!\\d)(?:\\d[ -]?){12,18}\\d(?!\\d)");

    static final String CARD_NUMBER_MESSAGE =
            "That reference looks like a card number. Never type a card number here. Use the approval or authorisation code from the card machine slip instead.";

    /** True when the text holds something shaped like a card number. Nothing is checked against a card scheme. */
    static boolean looksLikeCardNumber(String text) {
        return text != null && CARD_LIKE.matcher(text).find();
    }

    /** Refuses a payment reference that looks like a card number. The message never repeats the number. */
    static void checkReference(String ref) {
        if (looksLikeCardNumber(ref)) throw new BusinessException(CARD_NUMBER_MESSAGE);
    }

    static final String VOUCHER_MESSAGE =
            "Voucher payments are not accepted here because a voucher cannot be checked. Take another payment method, or ask a manager.";

    /** True when the sale uses the VOUCHER tender, on its own or as a split leg. */
    static boolean usesVoucher(ProcessSaleRequest req) {
        if ("VOUCHER".equals(req.paymentMethod())) return true;
        return req.splitPayments() != null && req.splitPayments().stream().anyMatch(l -> l != null && "VOUCHER".equals(l.paymentMethod()));
    }

    /** G0: null when the sale may go ahead. An exchange creates its own voucher leg and is never refused here. */
    static String voucherProblem(ProcessSaleRequest req, boolean restrict, boolean viaExchange) {
        return restrict && !viaExchange && usesVoucher(req) ? VOUCHER_MESSAGE : null;
    }

    static final String ACCOUNT_NEEDS_CUSTOMER = "A sale on account needs a customer. Choose one first, or take another payment method.";
    static final String ACCOUNT_CUSTOMER_BLOCKED = "This customer is blocked, so a sale cannot go on their account. Take another payment method, or ask a manager.";

    /** True when the sale puts any of its amount on account, on its own or as a split leg. */
    static boolean usesAccount(ProcessSaleRequest req) {
        if ("ACCOUNT".equals(req.paymentMethod())) return true;
        return req.splitPayments() != null && req.splitPayments().stream().anyMatch(l -> l != null && "ACCOUNT".equals(l.paymentMethod()));
    }

    /**
     * A1: null when the sale may go ahead. With the setting on, a sale on account needs a chosen customer who is not blocked.
     * Other payment methods are never affected. An exchange keeps its original customer and is not checked here.
     */
    static String accountProblem(ProcessSaleRequest req, boolean required, boolean viaExchange, boolean customerBlocked) {
        if (!required || viaExchange || !usesAccount(req)) return null;
        if (req.customerId() == null) return ACCOUNT_NEEDS_CUSTOMER;
        return customerBlocked ? ACCOUNT_CUSTOMER_BLOCKED : null;
    }

    /** Null means "no discount". */
    static boolean isPercent(BigDecimal pct) {
        return pct == null || (pct.signum() >= 0 && pct.compareTo(HUNDRED) <= 0);
    }

    /**
     * @param catalogueLine  true when the line points at a catalogue item
     * @param cataloguePrice the catalogue default price, or null when none is known
     * @return a message when this line needs a supervisor, empty when it is fine
     */
    static Optional<String> priceControlViolation(String itemName, boolean catalogueLine,
                                                  BigDecimal cataloguePrice, BigDecimal unitPrice,
                                                  BigDecimal discountPct, BigDecimal maxDiscountPct) {
        String label = itemName != null ? "'" + itemName + "'" : "this item";
        if (!catalogueLine) {
            return Optional.of("A supervisor must approve a custom item (" + label + ") because price control is on");
        }
        if (cataloguePrice != null && unitPrice.compareTo(cataloguePrice) != 0) {
            return Optional.of("Price for " + label + " must be " + cataloguePrice.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString()
                    + ". A supervisor must approve a different price");
        }
        if (discountPct != null && discountPct.compareTo(maxDiscountPct) > 0) {
            return Optional.of("Discount for " + label + " is above " + maxDiscountPct.stripTrailingZeros().toPlainString()
                    + "%. A supervisor must approve it");
        }
        return Optional.empty();
    }

    static Optional<String> transactionDiscountViolation(BigDecimal transactionDiscountPct, BigDecimal maxDiscountPct) {
        if (transactionDiscountPct != null && transactionDiscountPct.compareTo(maxDiscountPct) > 0) {
            return Optional.of("Sale discount is above " + maxDiscountPct.stripTrailingZeros().toPlainString()
                    + "%. A supervisor must approve it");
        }
        return Optional.empty();
    }
}
