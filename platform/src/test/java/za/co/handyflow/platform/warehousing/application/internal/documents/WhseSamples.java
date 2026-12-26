package za.co.handyflow.platform.warehousing.application.internal.documents;

import za.co.handyflow.platform.shared.document.DocumentBranding;
import za.co.handyflow.platform.warehousing.application.internal.documents.WhseDocModels.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

/** Made-up records for the Warehousing document tests. */
final class WhseSamples {

    private WhseSamples() {}

    static final ZoneId ZONE = ZoneId.of("Africa/Johannesburg");
    static final LocalDate TODAY = LocalDate.of(2026, 12, 26);
    static final Bank BANK = new Bank("Example Bank", "0001234567", "250000");
    static final Company VAT_CO = company("4000000000", BANK);
    static final Company CO = company(null, BANK);
    static final DocumentBranding BRAND = DocumentBranding.of(CO.name(), "TEAL", null, null, true);
    static final Care PLAIN = new Care(false, false, "AMBIENT"), CHILLED = new Care(false, true, "CHILLED"), HAZARDOUS = new Care(true, false, null);

    static BigDecimal d(String s) { return new BigDecimal(s); }

    static Company company(String vat, Bank bank) {
        return WhseLetterhead.company("Sample Storage Co", Map.of("street", "12 Example Road", "city", "Durban", "postalCode", "4017"), null,
                "031 000 0000", "accounts@example.co.za", vat, "2019/000000/07", bank);
    }

    static Invoice invoice(String status, String vat, String paid, String goodsCharged) {
        LocalDate from = LocalDate.of(2026, 11, 1), to = LocalDate.of(2026, 11, 30);
        BigDecimal subtotal = d("1000.00");
        return new Invoice("WHI-00042", status, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31), from, to, null,
                new Party("Billed to", "Foods <CC>", List.of("88 Specimen Street")), null,
                List.of(new SummaryLine("Storage", d("810.00")), new SummaryLine("Handling", d("190.00"))), subtotal, d(vat), subtotal.add(d(vat)), d(paid),
                d(goodsCharged), d("0"),
                List.of(new StorageLine("AAA", "Item A", 30, d("5400"), d("600"), d("4.50"), 30, d("810.0000"))), List.of(),
                List.of(new HandlingLine("05 Nov 2026", "Units picked", "100", "1.90", "190.00"), HandlingLine.total("190.00")), null, false);
    }

    static PackingSlip slip(String status, boolean backorder) {
        return new PackingSlip("PO-88164", status, TODAY, TODAY, TODAY, "Example Couriers", "EX 1", new Party("Deliver to", "Sample Hotel", List.of("1 Placeholder Drive", "Umhlanga 4319")),
                new Party("Sender", "Foods <CC>", List.of()), new Party("Dispatched from", "Durban main", List.of("12 Example Road")),
                List.of(new SlipLine("AAA", "Item A", null, "CASE", d("10"), d(backorder ? "8" : "10"), d(backorder ? "2" : "0"),
                                List.of(new LotQty("LOT1", LocalDate.of(2027, 3, 1), d("8"))), List.of(), CHILLED),
                        new SlipLine("BBB", "Item B", "6001000000017", "EACH", d("1"), d("1"), d("0"), List.of(), List.of("SER-1"), PLAIN)),
                List.of(new Pack(1, "BOX", 600, 400, 300, d("12.5")), new Pack(2, "PALLET", null, null, null, null)), null, null);
    }

    static Manifest manifest(String status) {
        return new Manifest("WDM-00017", status, "Example Couriers", "ND 000-000", "T. Example", null, "Durban main", Instant.parse("2026-12-26T05:40:00Z"), null, List.of(
                new ManifestOrder("PO-1", "Foods <CC>", "Sample Hotel", "1 Placeholder Drive\nUmhlanga", 2, d("20.5"), List.of(new ManifestLine("AAA", "Item A", "CASE", d("8"), CHILLED))),
                new ManifestOrder("PO-2", "Cleaning", "Sample School", "2 Demo Avenue", 1, null, List.of(new ManifestLine("BLEACH", "Bleach 25 l", "DRUM", d("3"), HAZARDOUS)))));
    }

    static StockStatement stock() {
        return new StockStatement(new Party("Stock owner", "Foods <CC>", List.of()), TODAY, "09:15", List.of(
                new StockLine("AAA", "Item A", "CASE", "Durban", "A-01", "LOT1", LocalDate.of(2028, 3, 1), "AVAILABLE", d("1240"), d("120")),
                new StockLine("AAA", "Item A", "CASE", "Durban", "A-02", "LOT0", LocalDate.of(2026, 12, 20), "AVAILABLE", d("10"), d("0")),
                new StockLine("BBB", "Item B", "EACH", "Durban", "QC-1", null, null, "QUARANTINE", d("5"), d("0"))));
    }

    static PackageLabel label(String reference, String address, Care care) {
        return new PackageLabel(reference, 2, 4, "BOX", d("18.25"), 600, 400, 400, "Sample Hotel and Conference Centre North Wing", address, "Foods <CC>", "Sample Storage Co",
                "12 Example Road\nDurban 4017", "031 000 0000", "Example Couriers", "EX 1", care, List.of(new LabelItem("A", d("1")), new LabelItem("B", d("1")), new LabelItem("C", d("1")),
                new LabelItem("D", d("1")), new LabelItem("E", d("1")), new LabelItem("F", d("1"))));
    }
}
