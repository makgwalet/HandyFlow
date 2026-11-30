package za.co.handyflow.platform.catalogue.domain.model;

import za.co.handyflow.platform.shared.document.DocumentFormat;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.TreeMap;

/**
 * Pure rules for the customer price list PDF: which price is printed (with or without VAT), and how items are grouped
 * under category headings. Cost is not an input here on purpose, so it cannot reach the printout.
 */
public final class PriceSheetRules {
    private PriceSheetRules() {}

    public static final String NO_CATEGORY = "Other items";

    /** One sellable item. {@code vatRate} is a percentage; {@code exempt} items carry no VAT. */
    public record Row(String name, String sku, String unit, String category, BigDecimal price, BigDecimal vatRate, boolean exempt) {}

    public record Line(String name, String sku, String unit, String priceText) {
        public boolean hasSku() { return sku != null && !sku.isBlank(); }
    }

    public record Group(String heading, List<Line> lines) {}

    /** The printed price: as stored (excluding VAT), or with VAT added and rounded to the cent. */
    public static BigDecimal printed(BigDecimal price, BigDecimal vatRate, boolean exempt, boolean inclusive) {
        BigDecimal p = price == null ? BigDecimal.ZERO : price;
        if (!inclusive || exempt || vatRate == null || vatRate.signum() == 0) return p.setScale(2, RoundingMode.HALF_UP);
        return p.multiply(BigDecimal.ONE.add(vatRate.movePointLeft(2))).setScale(2, RoundingMode.HALF_UP);
    }

    /** Category headings A to Z with "Other items" last; items A to Z inside each; items with no price are left out. */
    public static List<Group> build(List<Row> rows, boolean inclusive) {
        TreeMap<String, List<Row>> byCategory = new TreeMap<>(Comparator
                .comparing((String h) -> NO_CATEGORY.equals(h)).thenComparing(String.CASE_INSENSITIVE_ORDER));
        for (Row r : rows) {
            if (r.price() == null) continue;
            String h = r.category() == null || r.category().isBlank() ? NO_CATEGORY : r.category().trim();
            byCategory.computeIfAbsent(h, k -> new ArrayList<>()).add(r);
        }
        List<Group> out = new ArrayList<>();
        byCategory.forEach((heading, items) -> {
            items.sort(Comparator.comparing(r -> r.name().toLowerCase(Locale.ROOT)));
            List<Line> lines = new ArrayList<>();
            for (Row r : items) lines.add(new Line(r.name(), r.sku(), r.unit(),
                    DocumentFormat.money(printed(r.price(), r.vatRate(), r.exempt(), inclusive))));
            out.add(new Group(heading, lines));
        });
        return out;
    }

    public static int count(List<Group> groups) { return groups.stream().mapToInt(g -> g.lines().size()).sum(); }
}
