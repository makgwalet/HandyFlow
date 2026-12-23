package za.co.handyflow.platform.warehousing.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Labels (0978): the ZPL text, the clean-up that keeps data from becoming printer commands, the plate rules, and the wiring. */
class WhseZplTest {

    private static final String ROOT = "src/main/java/za/co/handyflow/platform/warehousing/";
    private static String read(String rel) throws Exception { return Files.readString(Path.of(ROOT + rel)); }
    private static String strip(String src) { return src.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\n]*", ""); }
    private static String msg(Runnable r) { try { r.run(); return null; } catch (RuntimeException e) { return e.getClass().getSimpleName() + ":" + e.getMessage(); } }
    private static int count(String s, String sub) { int n = 0, i = 0; while ((i = s.indexOf(sub, i)) >= 0) { n++; i += sub.length(); } return n; }
    private static final WhseZpl.Size Z = WhseZpl.size(null, null, null, 100, 50);

    @Test
    void sizeDefaultsAndLimits() {
        assertThat(Z.widthMm()).isEqualTo(100);
        assertThat(Z.heightMm()).isEqualTo(50);
        assertThat(Z.dpmm()).isEqualTo(8);
        assertThat(msg(() -> WhseZpl.size(25, 20, 6, 100, 50))).isNull();
        assertThat(msg(() -> WhseZpl.size(210, 300, 12, 100, 50))).isNull();
        assertThat(msg(() -> WhseZpl.size(24, 50, 8, 100, 50)).contains("width")).isTrue();
        assertThat(msg(() -> WhseZpl.size(211, 50, 8, 100, 50)).contains("width")).isTrue();
        assertThat(msg(() -> WhseZpl.size(100, 19, 8, 100, 50)).contains("height")).isTrue();
        assertThat(msg(() -> WhseZpl.size(100, 301, 8, 100, 50)).contains("height")).isTrue();
        assertThat(msg(() -> WhseZpl.size(100, 50, 7, 100, 50)).contains("Dots per millimetre")).isTrue();
    }

    @Test
    void textCannotBecomePrinterCommands() {
        assertThat(WhseZpl.clean("a^FO10,10^FDb~DGc\\d", 99)).isEqualTo("aFO10,10FDbDGcd");
        assertThat(WhseZpl.clean("two\nlines\ttab", 99)).isEqualTo("two lines tab");
        assertThat(WhseZpl.clean("a\u0001b", 99)).isEqualTo("a b");
        assertThat(WhseZpl.clean("  spaced   out  ", 99)).isEqualTo("spaced out");
        assertThat(WhseZpl.clean("abcdefghij", 5)).isEqualTo("abcde");
        assertThat(WhseZpl.clean(null, 5)).isEqualTo("");
        assertThat(WhseZpl.clean("Müller & Söhne", 99)).isEqualTo("Müller & Söhne");
        assertThat(WhseZpl.cleanLines("Line one\r\n\n^Line two\nthree\nfour", 20, 3)).isEqualTo("Line one\\&Line two\\&three");
        assertThat(WhseZpl.cleanLines(null, 20, 3)).isEqualTo("");
    }

    @Test
    void barcodeDataRules() {
        assertThat(WhseZpl.barcodeData(" A-01-02 ")).isEqualTo("A-01-02");
        assertThat(WhseZpl.barcodeData("AB^CD~E")).isEqualTo("ABCDE");
        assertThat(WhseZpl.barcodeData("x".repeat(40)).length()).isEqualTo(40);
        assertThat(msg(() -> WhseZpl.barcodeData("x".repeat(41))).contains("at most 40")).isTrue();
        assertThat(msg(() -> WhseZpl.barcodeData("Müller")).contains("plain letters")).isTrue();
        assertThat(msg(() -> WhseZpl.barcodeData("   ")) != null).isTrue();
        assertThat(msg(() -> WhseZpl.barcodeData(null)) != null).isTrue();
        assertThat(msg(() -> WhseZpl.barcodeData("^~")) != null).isTrue();
        assertThat(WhseZpl.asciiSafe("Ord-Ü^1~")).isEqualTo("Ord---1-");
        assertThat(WhseZpl.asciiSafe("a\\b\u0001c\u007fd")).isEqualTo("a-b-c-d");
    }

    @Test
    void locationLabel() {
        String z = WhseZpl.location(Z, "A-01-02", "Zone A", "Pick face", null);
        assertThat(z.startsWith("^XA^CI28^PW800^LL400\n")).isTrue();
        assertThat(z.endsWith("^XZ\n")).isTrue();
        assertThat(z.contains("^BCN,")).isTrue();
        assertThat(z.contains("^FDA-01-02^FS")).isTrue();
        assertThat(count(z, "^FDA-01-02^FS")).isEqualTo(2); // the text and the barcode
        assertThat(z.contains("Zone A Pick face")).isTrue();
        String own = WhseZpl.location(Z, "A-01-02", null, null, "BC123");
        assertThat(own.contains("^FDBC123^FS")).isTrue();
        // a hostile description is cleaned, so it cannot add commands
        String bad = WhseZpl.location(Z, "A1", "z", "x^FO0,0^FDHACK^FS^XZ^XA", null);
        assertThat(count(bad, "^XA")).isEqualTo(1);
        assertThat(count(bad, "^XZ")).isEqualTo(1);
        assertThat(bad.contains("^FDHACK")).isFalse();
        WhseZpl.Size big = WhseZpl.size(60, 40, 12, 100, 50);
        assertThat(WhseZpl.location(big, "A1", null, null, null).startsWith("^XA^CI28^PW720^LL480\n")).isTrue();
    }

    @Test
    void itemLabelAndCopies() {
        String one = WhseZpl.item(Z, "Acme", "SKU-1", "Blue widget", "6001234567890", 1);
        assertThat(one.contains("^PQ")).isFalse();
        assertThat(one.contains("^FD6001234567890^FS")).isTrue();
        assertThat(one.contains("^FDBlue widget^FS")).isTrue();
        assertThat(one.contains("^FDAcme^FS")).isTrue();
        assertThat(WhseZpl.item(Z, "Acme", "SKU-1", "d", null, 3).contains("^PQ3")).isTrue();
        assertThat(WhseZpl.item(Z, "Acme", "SKU-1", "d", "", 1).contains("^BCN,")).isTrue();
        assertThat(count(WhseZpl.item(Z, "Acme", "SKU-1", "d", "", 1), "^FDSKU-1^FS")).isEqualTo(2);
        assertThat(msg(() -> WhseZpl.item(Z, "Acme", "SKU-1", "d", null, 20))).isNull();
        assertThat(msg(() -> WhseZpl.item(Z, "Acme", "SKU-1", "d", null, 21)).contains("Copies")).isTrue();
        assertThat(msg(() -> WhseZpl.item(Z, "Acme", "SKU-1", "d", null, 0)).contains("Copies")).isTrue();
        assertThat(msg(() -> WhseZpl.item(Z, "Acme", "Ünïcode-SKU", "d", null, 1)).contains("plain letters")).isTrue();
    }

    @Test
    void plateLabel() {
        WhseZpl.Size p = WhseZpl.size(null, null, null, 100, 150);
        String z = WhseZpl.plate(p, "LP0000000042", "JHB");
        assertThat(z.startsWith("^XA^CI28^PW800^LL1200\n")).isTrue();
        assertThat(count(z, "^FDLP0000000042^FS")).isEqualTo(2);
        assertThat(z.contains("^FDJHB^FS")).isTrue();
        assertThat(z.contains("^FDPALLET^FS")).isTrue();
    }

    @Test
    void shippingLabel() {
        WhseZpl.Size p = WhseZpl.size(null, null, null, 100, 150);
        String z = WhseZpl.shipping(p, "J. Smith", "1 Main Rd\nSandton\n2196", "SO-100", 2, 3, "Acme", new BigDecimal("12.5"));
        assertThat(z.contains("^FDJ. Smith^FS")).isTrue();
        assertThat(z.contains("^FD1 Main Rd\\&Sandton\\&2196^FS")).isTrue();
        assertThat(z.contains("Package 2 of 3  12.5 kg")).isTrue();
        assertThat(z.contains("^FDSO-100-P2^FS")).isTrue();
        assertThat(z.contains("^FDOrder SO-100^FS")).isTrue();
        assertThat(z.contains("^FDFrom Acme^FS")).isTrue();
        String noRef = WhseZpl.shipping(p, "x", "y", null, 1, 1, "Acme", null);
        assertThat(noRef.contains("^FDORDER-P1^FS")).isTrue();
        assertThat(noRef.contains(" kg")).isFalse();
        // an order reference with accents still prints: the barcode gets dashes
        assertThat(msg(() -> WhseZpl.shipping(p, "x", "y", "Bestellung-Ü1", 1, 1, "Acme", null))).isNull();
        assertThat(WhseZpl.shipping(p, "x", "y", "Bestellung-Ü1", 1, 1, "Acme", null).contains("^FDBestellung--1-P1^FS")).isTrue();
        String bad = WhseZpl.shipping(p, "a^XZ^XA", "b^FO1,1", "r", 1, 1, "c", null);
        assertThat(count(bad, "^XA")).isEqualTo(1);
    }

    @Test
    void plateNumbersAndVoidReason() {
        assertThat(WhseLabelRules.plateNumber(1)).isEqualTo("LP0000000001");
        assertThat(WhseLabelRules.plateNumber(9_999_999_999L)).isEqualTo("LP9999999999");
        assertThat(WhseLabelRules.plateNumber(123).length()).isEqualTo(12);
        assertThat(msg(() -> WhseLabelRules.plateNumber(0)) != null).isTrue();
        assertThat(msg(() -> WhseLabelRules.plateNumber(10_000_000_000L)) != null).isTrue();
        assertThat(msg(() -> WhseLabelRules.checkVoidReason("Wrong"))).isNull();
        assertThat(msg(() -> WhseLabelRules.checkVoidReason("abcd")) != null).isTrue();
        assertThat(msg(() -> WhseLabelRules.checkVoidReason("    ab    ")) != null).isTrue();
        assertThat(msg(() -> WhseLabelRules.checkVoidReason(null)) != null).isTrue();
        assertThat(msg(() -> WhseLabelRules.checkVoidReason("x".repeat(300)))).isNull();
        assertThat(msg(() -> WhseLabelRules.checkVoidReason("x".repeat(301))) != null).isTrue();
        assertThat(msg(() -> WhseLabelRules.checkCopies(20))).isNull();
        assertThat(msg(() -> WhseLabelRules.checkCopies(21)) != null).isTrue();
        assertThat(msg(() -> WhseLabelRules.checkCopies(0)) != null).isTrue();
    }

    // ── wiring ────────────────────────────────────────────────────────────

    private static String method(String src, String marker) {
        int i = src.indexOf(marker);
        int start = src.lastIndexOf("@Transactional", i);
        int next = src.indexOf("@Transactional", i);
        return src.substring(start, next < 0 ? src.length() : next);
    }

    @Test
    void serviceIssuesVoidsAndReprints() throws Exception {
        String svc = strip(read("application/internal/WhseLabelService.java"));
        String issue = method(svc, "public IssuedPlates issuePlates");
        assertThat(issue.contains("if (actor == null) throw new AccessDeniedException")).isTrue();
        assertThat(issue.contains("count < 1 || count > WhseZpl.MAX_LABELS")).isTrue();
        assertThat(issue.contains("FROM whse_warehouses WHERE id = ? AND tenant_id = ? AND active AND deleted_at IS NULL")).isTrue();
        assertThat(issue.contains("WhseLabelRules.plateNumber(sequences.nextValue(tenantId, PLATE_SEQUENCE))")).isTrue();
        assertThat(issue.contains("INSERT INTO whse_license_plates (id, tenant_id, plate_number, warehouse_id, issued_by)")).isTrue();
        assertThat(issue.contains("\"WHSE_PLATES_ISSUED\"")).isTrue();
        String reprint = method(svc, "public Labels reprintPlates");
        assertThat(reprint.contains("if (!\"ISSUED\".equals(p.status())) throw new IllegalStateException")).isTrue();
        String vd = method(svc, "public Plate voidPlate");
        assertThat(vd.contains("WhseLabelRules.checkVoidReason(reason)")).isTrue();
        assertThat(vd.contains("FOR UPDATE")).isTrue();
        assertThat(vd.contains("if (!\"ISSUED\".equals(st.get(0))) throw new IllegalStateException")).isTrue();
        assertThat(vd.contains("SET status = 'VOIDED'")).isTrue();
        assertThat(vd.contains("DELETE")).isFalse();
        assertThat(svc.contains("DELETE FROM whse_license_plates")).isFalse();
        assertThat(svc.contains("if (ids.size() > WhseZpl.MAX_LABELS)")).isTrue();
        assertThat(svc.contains("new LinkedHashSet<>(ids).size() != ids.size()")).isTrue();
        assertThat(svc.contains("tenant_id = ? AND deleted_at IS NULL AND id IN (")).isTrue();
    }

    @Test
    void migrationAndController() throws Exception {
        String sql = Files.readString(Path.of("src/main/resources/db/migration/V1493__warehousing_licence_plates.sql"));
        assertThat(sql.contains("UNIQUE (tenant_id, plate_number)")).isTrue();
        assertThat(sql.contains("CHECK (status IN ('ISSUED', 'VOIDED'))")).isTrue();
        assertThat(sql.contains("length(btrim(void_reason)) >= 5")).isTrue();
        assertThat(sql.contains("REFERENCES whse_warehouses (tenant_id, id)")).isTrue();
        String c = strip(read("api/WhseLabelController.java"));
        assertThat(c.contains("READ = \"hasAnyAuthority('WAREHOUSING_READ','WAREHOUSING_MANAGE','WAREHOUSING_ADMIN')\"")).isTrue();
        assertThat(c.contains("ISSUE = \"hasAnyAuthority('WAREHOUSING_RECEIVE','WAREHOUSING_MANAGE','WAREHOUSING_ADMIN')\"")).isTrue();
        assertThat(c.contains("VOID = \"hasAnyAuthority('WAREHOUSING_MANAGE','WAREHOUSING_ADMIN')\"")).isTrue();
        String[][] map = {{" locations(", "READ"}, {" items(", "READ"}, {" plates(", "READ"}, {" issue(", "ISSUE"}, {" reprint(", "READ"}, {" voidPlate(", "VOID"}, {" packageLabel(", "READ"}};
        for (String[] p : map) {
            int at = c.indexOf(p[0]);
            assertThat(at > 0 && c.substring(Math.max(0, at - 450), at).contains("@PreAuthorize(" + p[1] + ")")).isTrue();
        }
        assertThat(c.split("featureGuard.requireModule\\(\"warehousing\"\\)", -1).length - 1).isEqualTo(7);
        assertThat(count(c, "size(req.size(), 100, 50)")).isEqualTo(2);
        assertThat(count(c, "size(req.size(), 100, 150)")).isEqualTo(2);
        assertThat(c.contains("packing.label(TenantContext.getTenantIdAsObject(), packageId)")).isTrue();
        assertThat(c.contains("WhseLabelRules.checkCopies(copies)")).isTrue();
    }
}
