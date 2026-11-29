package za.co.handyflow.platform.accounting.domain.rules;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * The boxes of a SARS VAT201 return, worked out from the ledger (audit section 2: "no SARS VAT201 field lines").
 *
 * <p><b>The ledger is the source of truth.</b> Output VAT and input VAT come from the VAT accounts for the period
 * ({@link VatReturnRules}); the preparer only <i>describes</i> them, so box 20 always equals output minus input in the
 * books and the return cannot drift away from the ledger. There are two kinds of entry:</p>
 * <ul>
 *   <li><b>Allocations</b> say which part of the VAT already in the ledger belongs to a special box:
 *       capital goods sold (box 1A, VAT-inclusive value), accommodation (boxes 5 and 7), change in use and exported
 *       second-hand goods (box 10) on the output side; and capital goods supplied (14), capital goods imported (14A),
 *       other goods imported (15A) and change in use (16) on the input side. What is left over is box 4 (standard-rated
 *       supplies) and box 15 (other goods and services supplied to you).</li>
 *   <li><b>Gross-ups</b> are amounts the books have netted against the <i>other</i> side, which SARS wants shown gross:
 *       credit notes issued (box 18) and bad debts (box 17) reduce output VAT in the books but are reported as input;
 *       credit notes received and debit notes issued (box 12) are reported as output but reduce input in the books. Each
 *       is added to both sides, so the net payable (box 20) is unchanged.</li>
 * </ul>
 * <p>The supplies values in boxes 2, 2A and 3 (zero-rated, exported, exempt) are not in the ledger, so they are entered.
 * Box 1 (standard-rated supplies, VAT-inclusive) is worked back from box 4 unless the preparer enters the actual value.
 * The diesel refund boxes (21 to 38) are not covered.</p>
 *
 * <p>Pure: no database, no clock. Amounts are rand and cents; VAT is rounded half up to the cent.</p>
 */
public final class Vat201Rules {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final BigDecimal SIXTY_PERCENT = new BigDecimal("0.60");
    private static final BigDecimal LARGE_DIFFERENCE = new BigDecimal("1.00");
    private static final int MAX_WHOLE_DIGITS = 13;

    private Vat201Rules() {}

    /** What the preparer enters. Every field is optional (blank means zero); none may be negative. */
    public record Entries(
            BigDecimal box1,    // standard-rated supplies, VAT-inclusive: leave blank to work it back from box 4
            BigDecimal box1A,   // capital goods and services supplied, VAT-inclusive
            BigDecimal box2,    // zero-rated supplies (excluding exports)
            BigDecimal box2A,   // exported goods
            BigDecimal box3,    // exempt and non-supplies
            BigDecimal box5,    // accommodation over 28 days (VAT-exclusive)
            BigDecimal box7,    // accommodation of 28 days or less (VAT-exclusive)
            BigDecimal box10,   // change in use and export of second-hand goods (VAT-inclusive)
            BigDecimal box12,   // other and imported services: VAT, grossed up on both sides
            BigDecimal box14,   // input VAT: capital goods and services supplied to you
            BigDecimal box14A,  // input VAT: capital goods imported by you
            BigDecimal box15A,  // input VAT: other goods imported by you
            BigDecimal box16,   // input VAT: change in use
            BigDecimal box17,   // input VAT: bad debts, grossed up on both sides
            BigDecimal box18) { // input VAT: other (credit notes issued, debit notes received), grossed up on both sides
        public static Entries empty() {
            return new Entries(null, null, null, null, null, null, null, null, null, null, null, null, null, null, null);
        }
    }

    /** Every box of the return. Values are rand, VAT is rand. */
    public record Boxes(
            BigDecimal b1, BigDecimal b1A, BigDecimal b2, BigDecimal b2A, BigDecimal b3,
            BigDecimal b4, BigDecimal b4A,
            BigDecimal b5, BigDecimal b6, BigDecimal b7, BigDecimal b8, BigDecimal b9,
            BigDecimal b10, BigDecimal b11, BigDecimal b12, BigDecimal b13,
            BigDecimal b14, BigDecimal b14A, BigDecimal b15, BigDecimal b15A, BigDecimal b16, BigDecimal b17, BigDecimal b18,
            BigDecimal b19, BigDecimal b20) {}

    /** {@code problems} stop the return being attached or the period closed; {@code warnings} are for the preparer. */
    public record Result(Boxes boxes, List<String> problems, List<String> warnings) {}

    private static BigDecimal nz(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }

    /** VAT contained in a VAT-inclusive value: value × r ÷ (100 + r). */
    static BigDecimal vatIn(BigDecimal inclusive, BigDecimal rate) {
        return inclusive.multiply(rate).divide(HUNDRED.add(rate), 2, RoundingMode.HALF_UP);
    }

    /** VAT on a VAT-exclusive value: value × r ÷ 100. */
    static BigDecimal vatOn(BigDecimal exclusive, BigDecimal rate) {
        return exclusive.multiply(rate).divide(HUNDRED, 2, RoundingMode.HALF_UP);
    }

    /** The reason the entries cannot be used, or null. */
    public static String entryProblem(Entries e) {
        if (e == null) return null;
        Object[][] boxes = {{"1", e.box1()}, {"1A", e.box1A()}, {"2", e.box2()}, {"2A", e.box2A()}, {"3", e.box3()},
                {"5", e.box5()}, {"7", e.box7()}, {"10", e.box10()}, {"12", e.box12()}, {"14", e.box14()}, {"14A", e.box14A()},
                {"15A", e.box15A()}, {"16", e.box16()}, {"17", e.box17()}, {"18", e.box18()}};
        for (Object[] b : boxes) {
            BigDecimal v = (BigDecimal) b[1];
            if (v == null) continue;
            if (v.signum() < 0) return "Box " + b[0] + " cannot be negative";
            BigDecimal plain = v.stripTrailingZeros();
            if (plain.scale() > 2) return "Box " + b[0] + " is in rand and cents: use at most 2 decimal places";
            if (plain.precision() - plain.scale() > MAX_WHOLE_DIGITS) return "Box " + b[0] + " is too large";
        }
        return null;
    }

    /**
     * @param ledgerOutput output VAT for the period in the ledger (VAT Output 2100, credits less debits)
     * @param ledgerInput  input VAT for the period in the ledger (VAT asset account, debits less credits)
     * @param ratePercent  the standard rate, e.g. 15
     */
    public static Result build(BigDecimal ledgerOutput, BigDecimal ledgerInput, BigDecimal ratePercent, Entries entries) {
        List<String> problems = new ArrayList<>(), warnings = new ArrayList<>();
        Entries e = entries == null ? Entries.empty() : entries;
        String entryProblem = entryProblem(e);
        if (entryProblem != null) problems.add(entryProblem);
        BigDecimal rate = ratePercent == null ? BigDecimal.ZERO : ratePercent;
        if (rate.signum() <= 0) problems.add("The standard VAT rate is not set, so the VAT boxes cannot be calculated");
        BigDecimal outLedger = nz(ledgerOutput), inLedger = nz(ledgerInput);
        boolean usable = entryProblem == null && rate.signum() > 0;
        if (!usable) {
            BigDecimal z = BigDecimal.ZERO;
            return new Result(new Boxes(z, z, z, z, z, z, z, z, z, z, z, z, z, z, z, outLedger, z, z, z, z, z, z, z, inLedger, outLedger.subtract(inLedger)),
                    problems, warnings);
        }

        BigDecimal b1A = nz(e.box1A()), b5 = nz(e.box5()), b7 = nz(e.box7()), b10 = nz(e.box10());
        BigDecimal b12 = nz(e.box12()), b17 = nz(e.box17()), b18 = nz(e.box18());
        BigDecimal b14 = nz(e.box14()), b14A = nz(e.box14A()), b15A = nz(e.box15A()), b16 = nz(e.box16());

        // Output side
        BigDecimal b4A = vatIn(b1A, rate);
        BigDecimal b6 = b5.multiply(SIXTY_PERCENT).setScale(2, RoundingMode.HALF_UP);
        BigDecimal b8 = b6.add(b7);
        BigDecimal b9 = vatOn(b8, rate);
        BigDecimal b11 = vatIn(b10, rate);
        BigDecimal outAllocated = b4A.add(b9).add(b11);
        BigDecimal b4 = outLedger.add(b17).add(b18).subtract(outAllocated);
        BigDecimal b13 = b4.add(b4A).add(b9).add(b11).add(b12);

        // Input side
        BigDecimal inAllocated = b14.add(b14A).add(b15A).add(b16);
        BigDecimal b15 = inLedger.add(b12).subtract(inAllocated);
        BigDecimal b19 = b14.add(b14A).add(b15).add(b15A).add(b16).add(b17).add(b18);

        if (b4.signum() < 0)
            problems.add("Output VAT left for box 4 is negative (R" + b4.toPlainString() + "): the ledger has R" + outLedger.toPlainString()
                    + " output VAT for the period, and the other boxes take more. Check boxes 1A, 5, 7, 10, 17 and 18");
        if (b15.signum() < 0)
            problems.add("Input VAT left for box 15 is negative (R" + b15.toPlainString() + "): the ledger has R" + inLedger.toPlainString()
                    + " input VAT for the period, and boxes 14, 14A, 15A and 16 take more");

        BigDecimal b1 = e.box1() != null ? e.box1()
                : b4.signum() > 0 ? b4.multiply(HUNDRED.add(rate)).divide(rate, 2, RoundingMode.HALF_UP) : BigDecimal.ZERO;
        if (e.box1() != null) {
            BigDecimal expected = vatIn(b1, rate);
            if (expected.subtract(b4).abs().compareTo(LARGE_DIFFERENCE) > 0)
                warnings.add("Box 1 gives VAT of R" + expected.toPlainString() + " but the books have R" + b4.toPlainString()
                        + " for box 4. SARS asks about large differences: check the value or the postings");
        }

        Boxes boxes = new Boxes(b1, b1A, nz(e.box2()), nz(e.box2A()), nz(e.box3()), b4, b4A, b5, b6, b7, b8, b9, b10, b11, b12, b13,
                b14, b14A, b15, b15A, b16, b17, b18, b19, b13.subtract(b19));
        return new Result(boxes, problems, warnings);
    }
}
