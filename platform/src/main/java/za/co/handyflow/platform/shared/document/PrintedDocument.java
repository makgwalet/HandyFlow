package za.co.handyflow.platform.shared.document;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/** The documents that were drawn with iText and are being replaced one by one. The key is the name used in the setting {@code app.documents.new-look}. */
public enum PrintedDocument {
    CLINIC_MEDICAL_CERTIFICATE, CLINIC_REFERRAL, CLINIC_PRESCRIPTION, CLINIC_VISIT_SUMMARY, CLINIC_CONSENT_RECORD, CLINIC_LETTER,
    CLINIC_PATIENT_INVOICE, CLINIC_CLAIM_RECORD, CLINIC_STATEMENT, CLINIC_CREDIT_NOTE, CLINIC_LAB_SUMMARY,
    CRM_CUSTOMER_PROFILE, CRM_POPIA_EXPORT, EVENT_TICKET, EVENT_CLOSE_OUT;

    public String key() { return name().toLowerCase(Locale.ROOT).replace('_', '-'); }

    static Optional<PrintedDocument> of(String key) {
        return Arrays.stream(values()).filter(d -> d.key().equals(key)).findFirst();
    }
}
