package za.co.handyflow.platform.shared;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * The VAT on an invoice of a module, line by line. The module says what it sells and for how much; the company's setting on the invoice date and the kind of supply decide the rest.
 * No module works out VAT itself (VatIsDecidedInOnePlaceTest).
 * <p>
 * A person may lower a line to zero-rated or exempt with a reason. Nothing can add VAT for a company that is not registered.
 * <p>
 * Each line is rounded half up to the cent, as Invoicing does, and the invoice is the sum of its lines.
 */
@Component
public class InvoiceVat {

    public enum Type { STANDARD, ZERO_RATED, EXEMPT, NOT_REGISTERED }

    /** What a line sells. A null type waits for a tax adviser: until then a registered company's invoice with such a line is made as before. */
    public enum Supply {
        BOOKKEEPING(Type.STANDARD), PAYROLL(Type.STANDARD), PLACEMENT(Type.STANDARD), TEMP_STAFF(Type.STANDARD), BOOKING_AGENCY(Type.STANDARD),
        WAREHOUSE_HANDLING(Type.STANDARD), FACILITIES(Type.STANDARD), LEGAL(Type.STANDARD),
        WAREHOUSE_STORAGE(null), COLLECTIONS_COMMISSION(null), TRAINING(null), INSURANCE_COMMISSION(null);

        private final Type standard;
        Supply(Type standard) { this.standard = standard; }
    }

    public static final String MIXED = "MIXED";

    public record Line(Supply supply, BigDecimal net) {}

    /** Part of a request: lower this line (from 1, or every line when empty) to ZERO_RATED or EXEMPT. */
    public record Lower(Integer line, String type, String reason) {}

    /** {@code type} is null on an invoice made the old way. */
    public record LineVat(Type type, BigDecimal ratePercent, BigDecimal vat, String reason) {}

    public record Result(BigDecimal net, BigDecimal vat, BigDecimal total, List<LineVat> lines) {

        /** The one type of all lines, MIXED, or null on an invoice made the old way. */
        public String type() {
            List<Type> t = lines.stream().map(LineVat::type).distinct().toList();
            return t.size() > 1 ? MIXED : t.isEmpty() || t.get(0) == null ? null : t.get(0).name();
        }

        /** The rate charged, 0 when no line has VAT, null on an invoice made the old way. */
        public BigDecimal rate() { return type() == null ? null : lines.stream().map(LineVat::ratePercent).max(BigDecimal::compareTo).orElseThrow(); }

        public String reason() { return lines.stream().map(LineVat::reason).filter(Objects::nonNull).distinct().reduce((a, b) -> a + "; " + b).map(r -> r.length() > 300 ? r.substring(0, 300) : r).orElse(null); }
    }

    /** How a module billed before its company was switched over. Kept until every company is. */
    public sealed interface Before {
        /** No VAT at all. */
        static Before none() { return new Rate(BigDecimal.ZERO); }
        /** The module's own rate setting. */
        static Before rate(BigDecimal percent) { return new Rate(percent); }
        /** The tick on the screen, at the platform's rate. */
        static Before ticked(boolean tick) { return new Ticked(tick); }
    }
    record Rate(BigDecimal percent) implements Before {}
    record Ticked(boolean tick) implements Before {}

    private static final BigDecimal HUNDRED = new BigDecimal("100"), NIL = new BigDecimal("0.00");

    private final CompanyVat company;
    private final VatRateProvider platform;
    private final Map<Supply, Type> answers = new EnumMap<>(Supply.class);

    /** @param answers what the tax adviser decided, such as {@code WAREHOUSE_STORAGE=STANDARD,TRAINING=EXEMPT}. A wrong name stops the start. */
    public InvoiceVat(CompanyVat company, VatRateProvider platform, @Value("${handyflow.vat.treatments:}") String answers) {
        this.company = company;
        this.platform = platform;
        for (Supply s : Supply.values()) if (s.standard != null) this.answers.put(s, s.standard);
        for (String a : (answers == null ? "" : answers).split(",")) {
            if (a.isBlank()) continue;
            String[] kv = a.trim().split("\\s*=\\s*");
            Type type = kv.length == 2 ? Type.valueOf(kv[1].toUpperCase(java.util.Locale.ROOT)) : null;
            if (type == null || type == Type.NOT_REGISTERED) throw new IllegalStateException("handyflow.vat.treatments: write SUPPLY=STANDARD, ZERO_RATED or EXEMPT, not '" + a.trim() + "'");
            this.answers.put(Supply.valueOf(kv[0].toUpperCase(java.util.Locale.ROOT)), type);
        }
    }

    /** The supplies whose treatment is still open. */
    public List<Supply> open() { return Arrays.stream(Supply.values()).filter(s -> !answers.containsKey(s)).toList(); }

    public Result one(TenantId tenant, LocalDate day, Before before, List<Lower> lower, Supply supply, BigDecimal net) {
        return on(tenant, day, before, lower, List.of(new Line(supply, net)));
    }

    /** The VAT on an invoice dated {@code day}. */
    public Result on(TenantId tenant, LocalDate day, Before before, List<Lower> lower, List<Line> lines) {
        CompanyVat.Status s = company.at(tenant, day);
        List<Lower> asked = lower == null ? List.of() : lower;
        for (Lower l : asked) check(l, lines.size());
        List<Supply> waiting = s.on() && s.registered() ? lines.stream().map(Line::supply).filter(x -> !answers.containsKey(x)).distinct().toList() : List.of();
        if (!s.on() || !waiting.isEmpty()) {
            if (!asked.isEmpty()) throw refuse(waiting.isEmpty() ? "A line can be zero-rated or exempt once the company's VAT setting applies to every module (Settings, Company VAT)."
                    : "How VAT works for this kind of invoice is still waiting for the tax adviser, so a line cannot be lowered yet.", "VAT_LOWER_NOT_READY");
            return old(before, lines);
        }
        List<LineVat> out = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            int no = i + 1;
            Lower l = asked.stream().filter(x -> x.line() != null && x.line() == no).findFirst().orElse(asked.stream().filter(x -> x.line() == null).findFirst().orElse(null));
            out.add(line(s, lines.get(i), l));
        }
        return result(lines, out);
    }

    /** The rate a line gets when the module keeps a tick to leave VAT out (Accountant): never above 0 for a company that is switched over and not registered. */
    public BigDecimal tickedRate(TenantId tenant, LocalDate day, boolean tick) {
        CompanyVat.Status s = company.at(tenant, day);
        return !tick || s.on() && !s.registered() ? BigDecimal.ZERO : s.on() ? s.ratePercent() : platform.ratePercent();
    }

    /** VAT on one amount, rounded half up to the cent. */
    public static BigDecimal of(BigDecimal net, BigDecimal ratePercent) {
        return net.multiply(ratePercent).divide(HUNDRED, 2, RoundingMode.HALF_UP);
    }

    /** Whether the document may be called a tax invoice: VAT applies to at least one line, at the standard or the zero rate. Never for a company that is not registered. */
    public static boolean taxInvoice(String type) { return "STANDARD".equals(type) || "ZERO_RATED".equals(type) || MIXED.equals(type); }

    /** What to print beside the VAT amount: "VAT 15%", "VAT, zero-rated", "VAT, exempt" or null when the company is not registered. */
    public static String label(String type, BigDecimal rate) {
        if (type == null || "NOT_REGISTERED".equals(type)) return null;
        return "ZERO_RATED".equals(type) ? "VAT, zero-rated" : "EXEMPT".equals(type) ? "VAT, exempt" : "VAT " + rate.stripTrailingZeros().toPlainString() + "%";
    }

    private LineVat line(CompanyVat.Status s, Line line, Lower l) {
        if (!s.registered()) return new LineVat(Type.NOT_REGISTERED, NIL, NIL, null);
        Type type = answers.get(line.supply());
        if (l != null) return new LineVat(Type.valueOf(l.type()), NIL, NIL, l.reason().trim());
        if (type != Type.STANDARD) return new LineVat(type, NIL, NIL, "Rule for every invoice of this kind");
        return new LineVat(type, s.ratePercent(), of(line.net(), s.ratePercent()), null);
    }

    private Result old(Before before, List<Line> lines) {
        BigDecimal rate = switch (before) { case Rate r -> r.percent() == null ? BigDecimal.ZERO : r.percent(); case Ticked t -> t.tick() ? platform.ratePercent() : BigDecimal.ZERO; };
        BigDecimal net = lines.stream().map(Line::net).reduce(BigDecimal.ZERO, BigDecimal::add), vat = of(net, rate);
        // The amount for the whole invoice, as it was: the lines carry no VAT of their own.
        return new Result(net, vat, net.add(vat), lines.stream().map(x -> new LineVat(null, null, null, null)).toList());
    }

    private static Result result(List<Line> lines, List<LineVat> vat) {
        BigDecimal net = lines.stream().map(Line::net).reduce(BigDecimal.ZERO, BigDecimal::add), v = vat.stream().map(LineVat::vat).reduce(NIL, BigDecimal::add);
        return new Result(net, v, net.add(v), List.copyOf(vat));
    }

    private static void check(Lower l, int lines) {
        if (!"ZERO_RATED".equals(l.type()) && !"EXEMPT".equals(l.type())) throw refuse("A line can be lowered to ZERO_RATED or EXEMPT, nothing else.", "VAT_LOWER_TYPE");
        if (l.reason() == null || l.reason().trim().length() < 5) throw refuse("Say why the line is zero-rated or exempt (at least 5 characters). The reason is kept with the invoice.", "VAT_LOWER_REASON");
        if (l.reason().trim().length() > 300) throw refuse("Keep the reason to 300 characters.", "VAT_LOWER_REASON");
        if (l.line() != null && (l.line() < 1 || l.line() > lines)) throw refuse("This invoice has no line " + l.line() + ".", "VAT_LOWER_LINE");
    }

    private static HandyFlowException refuse(String message, String code) { return new HandyFlowException(message, HttpStatus.BAD_REQUEST, code); }
}
