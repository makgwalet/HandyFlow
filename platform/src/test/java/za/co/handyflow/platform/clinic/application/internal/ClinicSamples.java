package za.co.handyflow.platform.clinic.application.internal;

import za.co.handyflow.platform.clinic.domain.model.*;
import za.co.handyflow.platform.shared.document.PrintedLook;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;

/** Invented data for the clinic's account and laboratory papers. No real person, practice or result. */
public final class ClinicSamples {

    private ClinicSamples() {}

    public static final UUID ID = UUID.fromString("00000000-0000-0000-0000-000000000002");
    public static final String COMPANY = "Sample Family Practice";
    public static final LocalDate TODAY = LocalDate.of(2026, 12, 31);

    /** Letters of Tshivenda, French, German and Slavic names: the earlier papers left some of them out. */
    public static ClinicPatient patient(String first, String last) {
        return PrintedLook.entity(ClinicPatient.class, "id", ID, "firstName", first, "lastName", last, "fullName", first + " " + last, "idNumber", "0000000000000", "dateOfBirth", LocalDate.of(1990, 1, 1));
    }
    public static ClinicPatient patient() { return patient("Zoë", "Ñkosi-Müller"); }

    public static ClinicPractitioner practitioner() {
        return PrintedLook.entity(ClinicPractitioner.class, "id", ID, "fullName", "Renée Müller", "hpcsaNumber", "MP 0000000", "practiceNumber", "0000000", "specialty", "General practice");
    }

    public static ClinicClaim claim(int lines) {
        String[] what = {"Consultation, 15 to 30 minutes", "Dressing of a small wound with sterile material", "Sample medicine 500 mg tablets", "Consumables – gloves & gauze"};
        String[] type = {"CONSULTATION", "PROCEDURE", "MEDICINE", "CONSUMABLE"};
        List<ClinicClaimLine> ls = new ArrayList<>();
        BigDecimal gross = BigDecimal.ZERO, scheme = BigDecimal.ZERO;
        for (int i = 0; i < lines; i++) {
            BigDecimal price = new BigDecimal(120 + (i * 37) % 900).setScale(2), qty = new BigDecimal(i % 4 == 2 ? "20" : "1"), g = price.multiply(qty), s = g.multiply(new BigDecimal("0.8")).setScale(2);
            gross = gross.add(g);
            scheme = scheme.add(s);
            ls.add(PrintedLook.entity(ClinicClaimLine.class, "id", UUID.randomUUID(), "lineType", type[i % 4], "tariffCode", i % 4 == 2 ? null : "01" + (90 + i % 9), "nappiCode", i % 4 == 2 ? "700000" + i % 9 : null,
                    "icd10Code", i % 3 == 0 ? "Z00.0" : null, "description", what[i % 4], "quantity", qty, "unitPrice", price, "grossAmount", g, "schemePortion", s, "patientPortion", g.subtract(s)));
        }
        return PrintedLook.entity(ClinicClaim.class, "id", ID, "patientId", ID, "practitionerId", ID, "status", "PARTIALLY_PAID", "schemeName", "Sample Medical Scheme", "memberNumber", "000000000",
                "dependentCode", "01", "referenceNumber", "REF-0001", "grossAmount", gross, "schemePortion", scheme, "patientPortion", gross.subtract(scheme), "submittedAt", Instant.parse("2026-12-14T08:00:00Z"),
                "createdAt", Instant.parse("2026-12-14T07:00:00Z"), "rejectionReason", "Line 2: tariff not on the member's benefit option", "lines", ls);
    }

    public static ClinicStatementOfAccountService.PatientStatement statement(int claims) {
        List<ClinicStatementOfAccountService.ClaimLine> cs = new ArrayList<>();
        List<ClinicStatementOfAccountService.PaymentLine> ps = new ArrayList<>();
        BigDecimal owed = BigDecimal.ZERO, paid = BigDecimal.ZERO, each = new BigDecimal("150.00");
        for (int i = 0; i < claims; i++) {
            BigDecimal g = new BigDecimal(450 + (i * 53) % 900).setScale(2), s = g.multiply(new BigDecimal("0.5")).setScale(2);
            owed = owed.add(g.subtract(s));
            cs.add(new ClinicStatementOfAccountService.ClaimLine(i % 5 == 4 ? null : "Sample Medical Scheme", LocalDate.of(2026, 1, 5).plusDays(i * 3L % 350), g, s, g.subtract(s), i % 3 == 0 ? "PAID" : "PARTIALLY_PAID"));
            if (i % 2 == 0) { paid = paid.add(each); ps.add(new ClinicStatementOfAccountService.PaymentLine(LocalDate.of(2026, 1, 9).plusDays(i * 3L % 340), i % 4 == 0 ? "CARD" : "EFT", each, i % 4 == 0 ? null : "PAY-" + (1000 + i))); }
        }
        BigDecimal back = new BigDecimal("50.00"), credited = new BigDecimal("25.00");
        return new ClinicStatementOfAccountService.PatientStatement("Zoë Ñkosi-Müller", "000 000 0000", null, LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31), cs, ps,
                owed, paid, owed.subtract(credited).subtract(paid).add(back), back, credited);
    }

    public static List<ClinicPatientRefundService.Refund> refunds() {
        return List.of(new ClinicPatientRefundService.Refund(ID, ID, ID, new BigDecimal("50.00"), "an internal reason that is never printed", ID, Instant.parse("2026-11-02T09:00:00Z"), new BigDecimal("50.00")));
    }

    public static ClinicCreditNoteService.CreditNote creditNote() {
        return new ClinicCreditNoteService.CreditNote(ID, 7, "PCN-0007", ID, ID, new BigDecimal("1250.00"), "an internal reason that is never printed", ID, Instant.parse("2026-12-20T10:00:00Z"));
    }

    public static ClinicLabResult labResult() {
        return PrintedLook.entity(ClinicLabResult.class, "id", ID, "patientId", ID, "source", "Sample Laboratory", "labReference", "LAB-0001", "collectedAt", Instant.parse("2026-12-10T06:30:00Z"),
                "interpretation", "Invented text. HbA1c is above the range on the report.\nRepeat the potassium test within one week.");
    }

    /** The last one has no flag at all. */
    public static List<Map<String, Object>> markers(int count) {
        String[][] m = {{"Haemoglobin", "13.8", "g/dL", "12.0 - 15.5", "N"}, {"HbA1c", "9.1", "%", "< 6.5", "H"}, {"Potassium", "3.1", "mmol/L", "3.5 - 5.1", "L"}, {"Creatinine", "71", "µmol/L", "45 - 90", null}};
        List<Map<String, Object>> out = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            String[] r = m[i % 4];
            Map<String, Object> x = new LinkedHashMap<>(Map.of("marker", r[0], "value", r[1], "unit", r[2], "refRange", r[3]));
            if (r[4] != null) x.put("flag", r[4]);
            out.add(x);
        }
        return out;
    }
}
