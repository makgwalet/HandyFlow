package za.co.handyflow.platform.property.domain.model;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class BankStatementTest {
    private static BigDecimal bd(String s) { return new BigDecimal(s); }

    @Test void reads_a_single_amount_column_with_quotes_and_junk_rows_above() {
        String csv = "Account 123456\n\nDate,Description,Reference,Amount\n2026-12-01,\"EFT Thandi, rent\",1A,8 500.00\n01/12/2026,Fee,,-35.50\n";
        var p = BankStatement.parse(csv);
        assertEquals(2, p.lines().size());
        assertEquals(LocalDate.of(2026, 12, 1), p.lines().get(0).date());
        assertEquals("EFT Thandi, rent", p.lines().get(0).description());
        assertEquals(bd("8500.00"), p.lines().get(0).amount());
        assertEquals(bd("-35.50"), p.lines().get(1).amount());
        assertTrue(p.problems().isEmpty());
    }

    @Test void reads_credit_and_debit_columns_and_semicolons() {
        var p = BankStatement.parse("Date;Details;Money in;Money out\n2026/12/02;RENT SMITH;1234,50;\n2026/12/03;ATM;;200,00\n");
        assertEquals(bd("1234.50"), p.lines().get(0).amount());
        assertEquals(bd("-200.00"), p.lines().get(1).amount());
    }

    @Test void reports_bad_lines_and_a_missing_header() {
        var p = BankStatement.parse("Date,Description,Amount\nnot a date,x,10\n2026-12-01,ok,abc\n2026-12-01,fine,10\n");
        assertEquals(1, p.lines().size());
        assertEquals(2, p.problems().size());
        assertFalse(BankStatement.parse("foo,bar\n1,2").problems().isEmpty());
        assertFalse(BankStatement.parse("").problems().isEmpty());
    }

    @Test void amounts_in_many_shapes() {
        assertEquals(bd("1234.50"), BankStatement.amount("R1,234.50"));
        assertEquals(bd("-123.00"), BankStatement.amount("(123.00)"));
        assertEquals(bd("-45.00"), BankStatement.amount("45.00-"));
        assertEquals(bd("1234.00"), BankStatement.amount("1,234"));
        assertEquals(bd("0.00").signum(), BankStatement.amount("").signum());
    }

    private static final UUID A = UUID.randomUUID(), B = UUID.randomUUID();
    private static final List<BankStatement.Candidate> LEASES = List.of(
            new BankStatement.Candidate(A, "Thandi Mokoena", "1A", bd("8500.00"), bd("8500.00")),
            new BankStatement.Candidate(B, "Pieter Mokoena", "2B", bd("9000.00"), bd("0")));

    private static BankStatement.Line line(String desc, String ref, String amt) {
        return new BankStatement.Line(1, LocalDate.of(2026, 12, 1), desc, ref, bd(amt));
    }

    @Test void matches_on_unit_and_amount_with_high_confidence() {
        var m = BankStatement.match(line("EFT CREDIT", "UNIT 1A", "8500.00"), LEASES);
        assertEquals(A, m.leaseId()); assertEquals("HIGH", m.confidence());
    }

    @Test void a_shared_surname_alone_is_not_enough_but_the_full_name_is() {
        assertNull(BankStatement.match(line("MOKOENA", "", "100.00"), LEASES));
        assertEquals(B, BankStatement.match(line("PIETER MOKOENA", "", "100.00"), LEASES).leaseId());
        assertEquals("MEDIUM", BankStatement.match(line("PIETER MOKOENA", "", "100.00"), LEASES).confidence());
    }

    @Test void money_out_and_unknown_lines_do_not_match() {
        assertNull(BankStatement.match(line("UNIT 1A", "", "-8500.00"), LEASES));
        assertNull(BankStatement.match(line("SOMEONE ELSE", "", "777.00"), LEASES));
    }

    @Test void the_same_line_gets_the_same_key_and_identical_lines_differ() {
        var l = line("EFT", "R", "10.00");
        assertEquals(BankStatement.dedupeKey(l, 0), BankStatement.dedupeKey(l, 0));
        assertFalse(BankStatement.dedupeKey(l, 0).equals(BankStatement.dedupeKey(l, 1)));
    }

    @Test void debit_order_file_quotes_and_blocks_formulas_and_picks_the_action_date() {
        String f = DebitOrderFile.csv(List.of(new DebitOrderFile.Row("=cmd", "123456", "000111", "CURRENT", bd("8500"), "RENT 1A")), LocalDate.of(2026, 12, 25));
        assertTrue(f.startsWith(DebitOrderFile.HEADER));
        assertTrue(f.contains("\"'=cmd\",\"123456\",\"000111\",\"CURRENT\",8500.00,\"RENT 1A\",2026-12-25"));
        assertEquals(LocalDate.of(2026, 12, 25), DebitOrderFile.actionDate(25, LocalDate.of(2026, 12, 20)));
        assertEquals(LocalDate.of(2027, 1, 5), DebitOrderFile.actionDate(5, LocalDate.of(2026, 12, 20)));
        assertEquals(LocalDate.of(2027, 2, 28), DebitOrderFile.actionDate(31, LocalDate.of(2027, 2, 1)));
        assertTrue(DebitOrderFile.collectsOn(31, LocalDate.of(2027, 2, 28)));
        assertFalse(DebitOrderFile.collectsOn(31, LocalDate.of(2027, 2, 27)));
        assertTrue(DebitOrderFile.collectsOn(25, LocalDate.of(2026, 12, 25)));
    }
}
