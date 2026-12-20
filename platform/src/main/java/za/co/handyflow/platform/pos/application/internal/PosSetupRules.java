package za.co.handyflow.platform.pos.application.internal;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * POS-2: the setup checklist a new business confirms before its first sale, and the diff that feeds the settings history.
 * Pure: no database, no clock.
 */
final class PosSetupRules {
    private PosSetupRules() {}

    /** What the checklist looks at. */
    record Flags(boolean priceControl, BigDecimal maxDiscountPct, boolean refundLimit, BigDecimal maxRefund,
                 boolean accurateCashUp, boolean recordPayments, boolean netRefunds, boolean restrictVoucher,
                 boolean requireCustomerForAccount, boolean useCompanyVat, boolean invoiceAccountSales,
                 String cashCode, String revenueCode, String vatCode) {}

    /** {@code blocking} items must be right before the first sale; the others are advice. */
    record Item(String key, String label, boolean ok, boolean blocking, String detail) {}

    static List<Item> checklist(Flags f) {
        List<Item> out = new ArrayList<>();
        out.add(new Item("priceControl", "Only managers change a price or give a big discount", f.priceControl(), true,
                f.priceControl() ? "Cashiers may discount up to " + pct(f.maxDiscountPct()) + "%." : "Turn price control on."));
        out.add(new Item("refundLimit", "Refunds above a limit need a manager", f.refundLimit(), true,
                f.refundLimit() ? "Cashiers may refund up to R" + money(f.maxRefund()) + "." : "Turn the refund limit on."));
        out.add(new Item("accurateCashUp", "Card, EFT and split sales count in the cash-up (and reach the ledger)", f.accurateCashUp(), true,
                f.accurateCashUp() ? "On." : "Without this, card and EFT takings never reach the ledger."));
        out.add(new Item("recordPayments", "A payment record is kept for each payment", f.recordPayments(), true,
                f.recordPayments() ? "On." : "Without this, refunds are not held to the way the sale was paid."));
        out.add(new Item("netRefunds", "The ledger is net of refunds", f.netRefunds(), true,
                f.netRefunds() ? "On." : "Without this, refunds never reach the ledger."));
        out.add(new Item("restrictVoucher", "Voucher payments are refused", f.restrictVoucher(), true,
                f.restrictVoucher() ? "On." : "A voucher cannot be checked, so a cash sale could be rung up as a voucher."));
        out.add(new Item("requireCustomerForAccount", "A sale on account needs a customer", f.requireCustomerForAccount(), true,
                f.requireCustomerForAccount() ? "On." : "Without this, goods can leave on account with nobody owing."));
        out.add(new Item("useCompanyVat", "VAT follows the company VAT setting", f.useCompanyVat(), false,
                f.useCompanyVat() ? "On." : "A business that is not VAT-registered would still charge 15%."));
        out.add(new Item("invoiceAccountSales", "Account sales raise a draft invoice", f.invoiceAccountSales(), false,
                f.invoiceAccountSales() ? "On." : "Needs the Invoicing module."));
        boolean codes = notBlank(f.cashCode()) && notBlank(f.revenueCode()) && notBlank(f.vatCode());
        out.add(new Item("glCodes", "Ledger accounts chosen", codes, false,
                "Cash " + f.cashCode() + ", sales " + f.revenueCode() + ", VAT " + f.vatCode() + ". Check these exist in your chart of accounts."));
        return out;
    }

    /** Labels of the blocking items that are not right; empty means the setup can be confirmed. */
    static List<String> blockers(List<Item> items) {
        List<String> out = new ArrayList<>();
        for (Item i : items) if (i.blocking() && !i.ok()) out.add(i.label());
        return out;
    }

    static String confirmProblem(List<Item> items) {
        List<String> b = blockers(items);
        return b.isEmpty() ? null : "Setup cannot be confirmed yet. Fix: " + String.join("; ", b) + ".";
    }

    /** The message a sale gets while setup is not confirmed. */
    static final String SETUP_PENDING =
            "POS setup is not finished. An owner or POS administrator must confirm the setup checklist in POS settings before the first sale.";

    /** One changed setting. */
    record Change(String setting, String oldValue, String newValue) {}

    /** Settings that differ between two snapshots, in the snapshot's order. Numbers compare by value ("20.0" equals "20.00"). */
    static List<Change> diff(Map<String, String> before, Map<String, String> after) {
        List<Change> out = new ArrayList<>();
        for (Map.Entry<String, String> e : after.entrySet()) {
            String was = before.get(e.getKey());
            if (!same(was, e.getValue())) out.add(new Change(e.getKey(), was, e.getValue()));
        }
        return out;
    }

    static boolean same(String a, String b) {
        if (Objects.equals(a, b)) return true;
        if (a == null || b == null) return false;
        try { return new BigDecimal(a).compareTo(new BigDecimal(b)) == 0; } catch (NumberFormatException e) { return false; }
    }

    static Map<String, String> ordered() { return new LinkedHashMap<>(); }

    private static boolean notBlank(String s) { return s != null && !s.isBlank(); }
    private static String pct(BigDecimal v) { return v == null ? "0" : v.stripTrailingZeros().toPlainString(); }
    private static String money(BigDecimal v) { return v == null ? "0.00" : v.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString(); }
}
