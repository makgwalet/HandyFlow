package za.co.handyflow.platform.vat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.shared.CompanyVat;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.InvoiceVat;
import za.co.handyflow.platform.shared.InvoiceVat.Before;
import za.co.handyflow.platform.shared.InvoiceVat.Line;
import za.co.handyflow.platform.shared.InvoiceVat.Lower;
import za.co.handyflow.platform.shared.InvoiceVat.Result;
import za.co.handyflow.platform.shared.InvoiceVat.Supply;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.VatRateProvider;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** The rules of an invoice's VAT, without a database. */
public class InvoiceVatTest {

    private static final VatRateProvider PLATFORM = new VatRateProvider(new BigDecimal("15.00"));
    /** For tests of modules: a company that is not switched over. */
    public static final InvoiceVat OFF = new InvoiceVat((t, d) -> CompanyVat.Status.OFF, PLATFORM, "");

    private static final TenantId T = TenantId.of(UUID.randomUUID());
    private static final LocalDate DAY = LocalDate.of(2027, 1, 20);

    private static InvoiceVat registered(String rate, String answers) { return new InvoiceVat((t, d) -> new CompanyVat.Status(true, true, new BigDecimal(rate), "4123456789"), PLATFORM, answers); }
    private static InvoiceVat notRegistered() { return new InvoiceVat((t, d) -> new CompanyVat.Status(true, false, new BigDecimal("0.00"), null), PLATFORM, ""); }
    private static Line line(String net) { return new Line(Supply.BOOKING_AGENCY, new BigDecimal(net)); }
    private static void is(String net, String vat, String total, String type, Result r) {
        assertEquals(net + " " + vat + " " + total + " " + type, r.net().setScale(2) + " " + r.vat().setScale(2) + " " + r.total().setScale(2) + " " + r.type());
    }
    private static void refused(String code, org.junit.jupiter.api.function.Executable e) { assertEquals(code, assertThrows(HandyFlowException.class, e).getErrorCode()); }

    @Test @DisplayName("A registered company charges its own rate, one that is not registered charges none, whatever was ticked")
    void statusDecides() {
        is("100.00", "15.00", "115.00", "STANDARD", registered("15.00", "").on(T, DAY, Before.ticked(false), null, List.of(line("100.00"))));
        is("100.00", "14.00", "114.00", "STANDARD", registered("14.00", "").on(T, DAY, Before.none(), null, List.of(line("100.00"))));
        is("100.00", "0.00", "100.00", "NOT_REGISTERED", notRegistered().on(T, DAY, Before.ticked(true), null, List.of(line("100.00"))));
    }

    @Test @DisplayName("Rounding: 3 x R33,33, on one line and on three")
    void rounding() {
        is("99.99", "15.00", "114.99", "STANDARD", registered("15.00", "").on(T, DAY, Before.none(), null, List.of(line("99.99"))));
        is("99.99", "15.00", "114.99", "STANDARD", registered("15.00", "").on(T, DAY, Before.none(), null, List.of(line("33.33"), line("33.33"), line("33.33"))));
        assertEquals(new BigDecimal("0.02"), InvoiceVat.of(new BigDecimal("0.10"), new BigDecimal("15.00")), "half a cent goes up");
    }

    @Test @DisplayName("A line is lowered with a reason, the others keep their VAT, and the invoice says MIXED")
    void lowering() {
        InvoiceVat v = registered("15.00", "");
        Result r = v.on(T, DAY, Before.none(), List.of(new Lower(2, "ZERO_RATED", " Export to Namibia ")), List.of(line("100.00"), line("50.00")));
        is("150.00", "15.00", "165.00", "MIXED", r);
        assertEquals("Export to Namibia", r.reason());
        assertEquals(0, new BigDecimal("15").compareTo(r.rate()));
        is("150.00", "0.00", "150.00", "EXEMPT", v.on(T, DAY, Before.none(), List.of(new Lower(null, "EXEMPT", "Exempt service")), List.of(line("100.00"), line("50.00"))));
        List<Line> one = List.of(line("100.00"));
        refused("VAT_LOWER_REASON", () -> v.on(T, DAY, Before.none(), List.of(new Lower(1, "EXEMPT", " ")), one));
        refused("VAT_LOWER_TYPE", () -> v.on(T, DAY, Before.none(), List.of(new Lower(1, "STANDARD", "Because I want")), one));
        refused("VAT_LOWER_LINE", () -> v.on(T, DAY, Before.none(), List.of(new Lower(2, "EXEMPT", "Exempt service")), one));
        refused("VAT_LOWER_NOT_READY", () -> OFF.on(T, DAY, Before.none(), List.of(new Lower(1, "EXEMPT", "Exempt service")), one));
        is("100.00", "0.00", "100.00", "NOT_REGISTERED", notRegistered().on(T, DAY, Before.none(), List.of(new Lower(1, "EXEMPT", "Exempt service")), one));
    }

    @Test @DisplayName("Not switched over: each module bills as it did, and the invoice carries no VAT type")
    void before() {
        List<Line> l = List.of(line("100.00"));
        is("100.00", "0.00", "100.00", "null", OFF.on(T, DAY, Before.none(), null, l));
        is("100.00", "15.00", "115.00", "null", OFF.on(T, DAY, Before.ticked(true), null, l));
        is("100.00", "0.00", "100.00", "null", OFF.on(T, DAY, Before.ticked(false), null, l));
        is("100.00", "14.00", "114.00", "null", OFF.on(T, DAY, Before.rate(new BigDecimal("14")), null, l));
        assertNull(OFF.on(T, DAY, Before.none(), null, l).rate());
    }

    @Test @DisplayName("Storage, collections commission, training and insurance commission wait for the tax adviser")
    void openQuestions() {
        assertEquals(List.of(Supply.WAREHOUSE_STORAGE, Supply.COLLECTIONS_COMMISSION, Supply.TRAINING, Supply.INSURANCE_COMMISSION), OFF.open());
        BigDecimal h = new BigDecimal("100.00");
        is("100.00", "0.00", "100.00", "null", registered("15.00", "").one(T, DAY, Before.none(), null, Supply.TRAINING, h));
        is("200.00", "0.00", "200.00", "null", registered("15.00", "").on(T, DAY, Before.none(), null, List.of(new Line(Supply.WAREHOUSE_STORAGE, h), new Line(Supply.WAREHOUSE_HANDLING, h))));
        is("100.00", "0.00", "100.00", "NOT_REGISTERED", notRegistered().one(T, DAY, Before.none(), null, Supply.TRAINING, h));
        refused("VAT_LOWER_NOT_READY", () -> registered("15.00", "").one(T, DAY, Before.none(), List.of(new Lower(1, "EXEMPT", "Exempt service")), Supply.TRAINING, h));

        InvoiceVat answered = registered("15.00", " training=exempt, WAREHOUSE_STORAGE = STANDARD ");
        is("100.00", "0.00", "100.00", "EXEMPT", answered.one(T, DAY, Before.none(), null, Supply.TRAINING, h));
        assertTrue(answered.one(T, DAY, Before.none(), null, Supply.TRAINING, h).reason() != null, "the database asks for a reason");
        is("200.00", "30.00", "230.00", "STANDARD", answered.on(T, DAY, Before.none(), null, List.of(new Line(Supply.WAREHOUSE_STORAGE, h), new Line(Supply.WAREHOUSE_HANDLING, h))));
        assertThrows(RuntimeException.class, () -> registered("15.00", "TRAINNING=EXEMPT"));
        assertThrows(RuntimeException.class, () -> registered("15.00", "TRAINING=NOT_REGISTERED"));
    }

    @Test @DisplayName("Only a registered company's document is a tax invoice")
    void title() {
        for (String yes : List.of("STANDARD", "ZERO_RATED", "MIXED")) assertTrue(InvoiceVat.taxInvoice(yes), yes);
        for (String no : List.of("NOT_REGISTERED", "EXEMPT")) assertFalse(InvoiceVat.taxInvoice(no), no);
        assertFalse(InvoiceVat.taxInvoice(null));
        assertEquals("VAT 15%", InvoiceVat.label("STANDARD", new BigDecimal("15.00")));
        assertNull(InvoiceVat.label("NOT_REGISTERED", BigDecimal.ZERO));
    }

    @Test @DisplayName("A tick never adds VAT for a company that is switched over and not registered")
    void tick() {
        assertEquals(0, notRegistered().tickedRate(T, DAY, true).signum());
        assertEquals(new BigDecimal("14.00"), registered("14.00", "").tickedRate(T, DAY, true));
        assertEquals(new BigDecimal("15.00"), OFF.tickedRate(T, DAY, true));
        assertEquals(0, registered("14.00", "").tickedRate(T, DAY, false).signum());
    }
}
