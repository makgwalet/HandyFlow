package za.co.handyflow.platform.accountant.application.internal.documents;

import za.co.handyflow.platform.accountant.application.internal.documents.AccDocModels.*;
import za.co.handyflow.platform.shared.document.DocumentBranding;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Realistic, invented inputs for every Accountant document (no real people or firms). */
final class AccDocFixtures {

    private AccDocFixtures() {}

    static BigDecimal m(String s) { return new BigDecimal(s); }
    static LocalDate d(String s) { return LocalDate.parse(s); }

    /** A 1×1 transparent PNG, enough to exercise the logo path. */
    static final String LOGO = "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg==";

    static final LocalDate TODAY = d("2026-12-07");

    static final Firm FIRM = new Firm("Mokoena & Partners Inc.", null, "2014/218734/21", "4710263548", "SAICA 20145583",
                List.of("2nd Floor, Block C, Hatfield Square", "1115 Burnett Street, Hatfield", "Pretoria, 0083"),
                "012 342 7781", "accounts@mokoenapartners.co.za",
                "First National Bank", "Mokoena & Partners Inc.", "62874519302", "250655", "Payment within 30 days of the invoice date. Interest may be charged on overdue accounts at the rate agreed in your engagement letter.");
    static final Firm NO_BANK = new Firm("Dube Bookkeeping Services", null, null, null, null,
                List.of("14 Jacaranda Street", "Polokwane, 0699"), "015 291 4410", "hello@dubebooks.co.za", null, null, null, null, null);

    static final Client CLIENT = new Client("Lethabo Civil Works (Pty) Ltd", "Lethabo Civils", "2019/482911/07", "9284716350", "4920187364",
                List.of("Unit 4, Silverton Industrial Park", "22 Watermeyer Street, Silverton", "Pretoria, 0184"), "finance@lethabocivils.co.za");

    static final List<Item> ITEMS = List.of(
                new Item("Monthly bookkeeping — October 2026", "Bank reconciliations, creditors and debtors · T. Nkosi", m("6.5"), "h", m("650.00"), m("15"), m("4225.00")),
                new Item("VAT201 return — period ending October 2026", "Preparation and eFiling submission · T. Nkosi", m("2"), "h", m("650.00"), m("15"), m("1300.00")),
                new Item("EMP201 — October 2026", "PAYE, UIF and SDL declaration · R. Pillay", m("1"), "h", m("580.00"), m("15"), m("580.00")),
                new Item("Management accounts review", "Partner review and meeting with directors · L. Mokoena", m("1.5"), "h", m("1450.00"), m("15"), m("2175.00")));
    static final BigDecimal SUB = m("8280.00"), VAT = m("1242.00"), TOT = m("9522.00");


    static DocumentBranding brand() { return DocumentBranding.of("Mokoena & Partners Inc.", "TEAL", LOGO, null, true); }
    static DocumentBranding plain() { return DocumentBranding.of("Dube Bookkeeping Services", "NAVY", null, null, true); }

    static Invoice taxInvoice() {
        Invoice inv = new Invoice("FN-2026-0142", "PARTIAL", d("2026-11-03"), d("2026-12-03"), CLIENT, ITEMS, SUB, VAT, TOT,
                List.of(new Payment(d("2026-11-28"), "EFT", "LETHABO FN142", m("5000.00"))), null, true, false, null, null, TODAY);
        return inv;
    }

    static Invoice draftInvoice() {
        Client sole = new Client("Thabo Maluleke", "Maluleke Plumbing", null, "0391827465", null, List.of("8 Marula Close", "Polokwane, 0700"), null);
        Invoice draft = new Invoice("FN-2026-0018", "DRAFT", d("2026-12-07"), d("2027-01-06"), sole,
                List.of(new Item("Annual financial statements 2026", "Compilation · 9 Nov 2026", m("7"), "h", m("450.00"), m("0"), m("3150.00")),
                        new Item("Income tax return (ITR12)", "Preparation and submission · 12 Nov 2026", m("2"), "h", m("450.00"), m("0"), m("900.00"))),
                m("3500.00"), BigDecimal.ZERO, m("3500.00"), List.of(), "Fixed fee as agreed in engagement letter EL-2.", false, false, null, null, TODAY);
        return draft;
    }

    static Invoice feeNoteWithTaxInvoice() {
        Invoice withTi = new Invoice("FN-2026-0139", "PAID", d("2026-10-31"), d("2026-11-30"), CLIENT, ITEMS, SUB, VAT, TOT,
                List.of(new Payment(d("2026-11-20"), "EFT", "FN139", TOT)), null, true, false, "TI-000027", d("2026-11-01"), TODAY);
        return withTi;
    }

    static CreditNote creditNote() {
        CreditNote cn = new CreditNote("CN-000004", d("2026-12-05"), "TI-000027", d("2026-11-01"),
                "The VAT201 for October was prepared twice in error. We are crediting the duplicate preparation time.",
                new Party("Mokoena & Partners Inc.", FIRM.addressLines(), List.of(new Fact("VAT no.", "4710263548"))), CLIENT,
                List.of(new Item("Credit against TI-000027: duplicate VAT201 preparation", null, BigDecimal.ONE, null, m("1300.00"), m("15"), m("1300.00"))),
                m("1300.00"), m("195.00"), m("1495.00"));
        return cn;
    }

    static Statement statement() {
        List<StatementLine> lines = List.of(
                new StatementLine(d("2026-09-30"), "FN-2026-0118", "Fee note — September services", m("8740.00"), null),
                new StatementLine(d("2026-10-10"), "EFT", "Payment — thank you", null, m("8740.00")),
                new StatementLine(d("2026-10-31"), "FN-2026-0139", "Fee note — October services", TOT, null),
                new StatementLine(d("2026-11-03"), "FN-2026-0142", "Fee note — management accounts", TOT, null),
                new StatementLine(d("2026-11-20"), "EFT", "Payment — thank you", null, TOT),
                new StatementLine(d("2026-11-28"), "EFT", "Payment — FN-2026-0142 (part)", null, m("5000.00")),
                new StatementLine(d("2026-11-30"), "FN-2026-0151", "Fee note — November bookkeeping", m("6670.00"), null));
        Statement stmt = new Statement(CLIENT, "LETH-0007", d("2026-12-07"), d("2026-09-01"), d("2026-12-07"), m("2415.00"), lines,
                List.of(new OpenItem("FN-2026-0097", d("2026-08-29"), d("2026-09-28"), m("2415.00"), BigDecimal.ZERO),
                        new OpenItem("FN-2026-0142", d("2026-11-03"), d("2026-12-03"), TOT, m("5000.00")),
                        new OpenItem("FN-2026-0151", d("2026-11-30"), d("2026-12-30"), m("6670.00"), BigDecimal.ZERO)));
        return stmt;
    }

    static GroupStatement groupStatement() {
        Statement stmt = statement();
        GroupStatement gs = new GroupStatement("Lethabo Group", TODAY, List.of(
                new GroupMember("Lethabo Civil Works (Pty) Ltd", stmt.openItems()),
                new GroupMember("Lethabo Plant Hire (Pty) Ltd", List.of(new OpenItem("FN-2026-0148", d("2026-11-15"), d("2026-12-15"), m("4140.00"), BigDecimal.ZERO))),
                new GroupMember("Lethabo Family Trust", List.of(new OpenItem("FN-2026-0110", d("2026-09-15"), d("2026-10-15"), m("2875.00"), m("1000.00"))))), true);
        return gs;
    }

    static Receipt receipt() {
        Receipt rc = new Receipt(AccDocRules.receiptNumber("FN-2026-0142", 1), CLIENT, d("2026-11-28"), "EFT", "LETHABO FN142",
                m("5000.00"), "FN-2026-0142", d("2026-11-03"), TOT, BigDecimal.ZERO, "Ruth Pillay");
        return rc;
    }

    static Letter letter() {
        String text = """
                Mokoena & Partners Inc.
                1 December 2026

                To: Lethabo Civil Works (Pty) Ltd

                ENGAGEMENT LETTER: Monthly bookkeeping, tax and payroll compliance (version 3)

                1. Services covered
                Monthly bookkeeping on your accounting system, including bank reconciliations and month-end journals.
                VAT201 returns (Category C, monthly) and EMP201 declarations, prepared and submitted on eFiling.
                Annual EMP501 reconciliations and IRP5 certificates for up to 40 employees.
                Monthly management accounts with a short commentary by the 15th of the following month.

                2. Services not covered
                Anything not listed above, including audit, review or assurance engagements, is not covered unless we agree it in writing.

                3. Fees
                A retainer of R 9 500.00 per billing period, as set out in the service schedule.
                Work outside the scope above is charged at our standard hourly rates, agreed with you before we start.
                Fees exclude VAT unless stated. Out-of-pocket costs are charged separately.

                4. Period
                This letter applies from 1 January 2027 until either of us ends it.

                5. Your responsibilities
                You will give us complete and accurate records and information on time, tell us about changes that affect our work, and remain responsible for your own tax and legal compliance and for the decisions you take.

                6. Our responsibilities
                We will do the services above with reasonable skill and care and keep your information confidential. We handle personal information as required by the Protection of Personal Information Act.

                7. Ending this letter
                Either of us may end it with 30 days' written notice. Fees for work done up to that date remain payable.

                Please confirm your acceptance by signing and returning a copy or replying to this letter.
                """;
        Letter letter = new Letter(CLIENT, 3, "Monthly bookkeeping, tax and payroll compliance", "SENT", text, d("2026-12-01"), null, null, null, null);
        return letter;
    }

    static TrialBalance trialBalance() {
        List<TbLine> tb = List.of(
                new TbLine("1000", "Bank — FNB Business Cheque", "ASSET", m("184220.15"), m("312480.00"), m("296115.40"), m("200584.75")),
                new TbLine("1100", "Trade receivables", "ASSET", m("412880.00"), m("298400.00"), m("312480.00"), m("398800.00")),
                new TbLine("1300", "VAT input", "ASSET", m("21844.10"), m("18320.55"), m("0"), m("40164.65")),
                new TbLine("1500", "Plant and equipment", "ASSET", m("1250000.00"), m("0"), m("0"), m("1250000.00")),
                new TbLine("1510", "Accumulated depreciation — plant", "ASSET", m("-375000.00"), m("0"), m("20833.33"), m("-395833.33")),
                new TbLine("1600", "Loan to director", "ASSET", m("0"), m("0"), m("0"), m("0")),
                new TbLine("2000", "Trade payables", "LIABILITY", m("-156330.00"), m("141220.00"), m("122140.55"), m("-137250.55")),
                new TbLine("2100", "VAT output", "LIABILITY", m("-53861.00"), m("0"), m("38921.74"), m("-92782.74")),
                new TbLine("2200", "PAYE, UIF and SDL payable", "LIABILITY", m("-48210.00"), m("48210.00"), m("49875.10"), m("-49875.10")),
                new TbLine("2500", "Instalment sale — Absa", "LIABILITY", m("-420000.00"), m("18500.00"), m("0"), m("-401500.00")),
                new TbLine("3000", "Share capital", "EQUITY", m("-1000.00"), m("0"), m("0"), m("-1000.00")),
                new TbLine("3100", "Retained earnings", "EQUITY", m("-613563.25"), m("0"), m("0"), m("-613563.25")),
                new TbLine("4000", "Contract revenue", "INCOME", m("-1712300.00"), m("0"), m("259478.26"), m("-1971778.26")),
                new TbLine("5000", "Materials and subcontractors", "EXPENSE", m("688120.00"), m("153840.40"), m("0"), m("841960.40")),
                new TbLine("5100", "Salaries and wages", "EXPENSE", m("498400.00"), m("62300.00"), m("0"), m("560700.00")),
                new TbLine("5200", "Fuel and plant running costs", "EXPENSE", m("131220.00"), m("17460.10"), m("0"), m("148680.10")),
                new TbLine("5300", "Depreciation", "EXPENSE", m("166666.64"), m("20833.33"), m("0"), m("187499.97")),
                new TbLine("5400", "Accounting fees", "EXPENSE", m("26913.36"), m("8280.00"), m("0"), m("35193.36")));
        TrialBalance tbDoc = new TrialBalance(CLIENT, 2026, 11,
                new YearState("Year ending 28 February 2027", "REVIEWED", "Thandi Nkosi", d("2026-12-04"), "Lerato Mokoena", d("2026-12-05"), null, null),
                tb, true, TODAY);
        return tbDoc;
    }
}
