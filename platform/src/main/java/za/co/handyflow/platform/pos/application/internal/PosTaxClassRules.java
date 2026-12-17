package za.co.handyflow.platform.pos.application.internal;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** T6: takings by tax class, sales less refunds. Pure. A line with no recorded class is its own row, never put in another. */
final class PosTaxClassRules {

    static final String NOT_RECORDED = "NOT_RECORDED";
    private static final List<String> ORDER = List.of("STANDARD", "ZERO_RATED", "EXEMPT", NOT_RECORDED);

    private PosTaxClassRules() {}

    record Row(String taxClass, BigDecimal net, BigDecimal vat, BigDecimal gross) {}

    record Line(String taxClass, BigDecimal net, BigDecimal vat, BigDecimal gross) {}

    record Result(List<Line> lines, Line total) {}

    private static String key(String c) { return c == null || c.isBlank() ? NOT_RECORDED : c; }

    static Result merge(List<Row> sales, List<Row> refunds) {
        Map<String, BigDecimal[]> m = new LinkedHashMap<>();
        for (String k : ORDER) m.put(k, new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO});
        add(m, sales, 1);
        add(m, refunds, -1);
        List<Line> out = new ArrayList<>();
        BigDecimal n = BigDecimal.ZERO, v = BigDecimal.ZERO, g = BigDecimal.ZERO;
        for (Map.Entry<String, BigDecimal[]> e : m.entrySet()) {
            BigDecimal[] a = e.getValue();
            boolean empty = a[0].signum() == 0 && a[1].signum() == 0 && a[2].signum() == 0;
            if (empty) continue;
            out.add(new Line(e.getKey(), a[0], a[1], a[2]));
            n = n.add(a[0]); v = v.add(a[1]); g = g.add(a[2]);
        }
        return new Result(out, new Line("TOTAL", n, v, g));
    }

    private static void add(Map<String, BigDecimal[]> m, List<Row> rows, int sign) {
        if (rows == null) return;
        for (Row r : rows) {
            BigDecimal[] a = m.computeIfAbsent(key(r.taxClass()), k -> new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO});
            a[0] = a[0].add(sign < 0 ? nz(r.net()).negate() : nz(r.net()));
            a[1] = a[1].add(sign < 0 ? nz(r.vat()).negate() : nz(r.vat()));
            a[2] = a[2].add(sign < 0 ? nz(r.gross()).negate() : nz(r.gross()));
        }
    }

    private static BigDecimal nz(BigDecimal x) { return x == null ? BigDecimal.ZERO : x; }
}
