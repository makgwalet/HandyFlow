package za.co.handyflow.platform.clinic.application.internal.document;

import za.co.handyflow.platform.clinic.application.internal.document.DocumentModel.*;
import za.co.handyflow.platform.shared.document.PrintedLook;

import java.time.LocalDate;
import java.util.*;

/** The six types of clinical document with invented content: no real person, practice, diagnosis or medicine. Built by the real rules. */
final class ClinicalSamples {

    private ClinicalSamples() {}

    static final LocalDate TODAY = LocalDate.of(2026, 12, 31);
    private static final ClinicalDocumentRules.Signer SIGNER = new ClinicalDocumentRules.Signer("Dr. Renée Müller", "HPCSA MP 0000000 · Practice no. 0000000 · General practice");

    static Letterhead head(String logo) {
        return new Letterhead("Sample Family Practice", List.of("12 Example Street, Testville, 0001", "Tel 000 000 0000 · Practice no. 0000000"),
                logo == null ? null : Base64.getDecoder().decode(logo.substring(logo.indexOf(',') + 1)));
    }

    static ClinicalDocumentRules.Person person(String name) { return new ClinicalDocumentRules.Person(name, "0000000000000", LocalDate.of(1990, 1, 1), "Female"); }

    static String text(int sentences) {
        StringBuilder s = new StringBuilder("Invented clinical text for a sample.");
        for (int i = 1; i <= sentences; i++) s.append(i % 4 == 0 ? "\n\n" : " ").append("Sentence ").append(i).append(" stands in for what a practitioner would write here and carries no clinical meaning.");
        return s.toString();
    }

    /** Type of document → its model, with the footer an issued one carries. {@code size} makes the free text and tables longer. */
    static Map<String, DocumentModel> all(String logo, String name, int size) {
        Letterhead lh = head(logo);
        var p = person(name);
        Map<String, DocumentModel> m = new LinkedHashMap<>();
        m.put("SICK_NOTE", ClinicalDocumentRules.sickNote(lh, p, SIGNER, LocalDate.of(2026, 12, 30), LocalDate.of(2026, 12, 30), LocalDate.of(2027, 1, 3),
                "Invented diagnosis text", "Light duty is possible after 3 January 2027.", TODAY).model());
        m.put("REFERRAL", ClinicalDocumentRules.referral(lh, p, SIGNER, "Dr. Sample Specialist", "Cardiology", text(size), "URGENT", "Invented complaint", "Invented diagnosis",
                List.of("I10", "E11.9"), "Invented treatment", null, TODAY).model());
        List<ClinicalDocumentRules.RxLine> rx = new ArrayList<>();
        for (int i = 0; i < size; i++) rx.add(new ClinicalDocumentRules.RxLine("Examplamine " + (i + 1) * 5 + " mg tablets", i % 6, "70000" + i % 9, "1 tablet", "twice a day", "7 days",
                i % 2 == 0 ? "Take with food and a full glass of water" : null, 14, i % 3));
        m.put("PRESCRIPTION", ClinicalDocumentRules.prescription(lh, p, new ClinicalDocumentRules.Prescriber("Renée Müller", "MP 0000000", "0000000", "General practice"), TODAY, rx, true, TODAY).model());
        List<ClinicalDocumentRules.Addendum> notes = new ArrayList<>();
        for (int i = 0; i < Math.max(1, size / 2); i++) notes.add(new ClinicalDocumentRules.Addendum("Correction", "30 Dec 2026 10:0" + i % 10, "Sample Nurse", "Invented addendum " + (i + 1) + (size > 9 ? ". " + text(12) : ".")));
        m.put("MEDICAL_REPORT", ClinicalDocumentRules.visitSummary(lh, p, "Renée Müller", TODAY, new ClinicalDocumentRules.Vitals("71.5 kg", "168 cm", "128/82", "74 bpm", "36.8 °C", "98 %"),
                "Invented complaint", "Invented diagnosis", List.of("I10"), "Invented plan", 14, notes, true, TODAY).model());
        m.put("CONSENT_FORM", ClinicalDocumentRules.consentRecord(lh, p, new ClinicalDocumentRules.ConsentFact("MEDICAL_AID_SHARING", "GRANTED", "WRITTEN", "Sample Receptionist", "30 December 2026 09:15", null), TODAY).model());
        List<Block> b = new ArrayList<>(List.of(TextBlock.of("31 December 2026"), new TextBlock("The Human Resources Manager", true, false), TextBlock.of("Sample Trading (Pty) Ltd"), new Spacer(6),
                new TextBlock("Re: " + name + " (DOB 1 January 1990)", true, false), new Heading(1, "Fitness for work"), TextBlock.of(text(size)), new Signature("Kind regards,", "Dr. Renée Müller", "HPCSA MP 0000000", null)));
        m.put("LETTER", new DocumentModel("Fitness for work", lh, b, null, true));
        m.replaceAll((k, d) -> new DocumentModel(d.title(), d.letterhead(), d.blocks(), "No. SN-000123 · Verify code ABCD-1234 at https://example.test/verify-document", true));
        return m;
    }

    static final Map<String, String> KEYS = Map.of("SICK_NOTE", "clinic-medical-certificate", "REFERRAL", "clinic-referral", "PRESCRIPTION", "clinic-prescription",
            "MEDICAL_REPORT", "clinic-visit-summary", "CONSENT_FORM", "clinic-consent-record", "LETTER", "clinic-letter");
}
