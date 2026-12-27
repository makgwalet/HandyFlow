package za.co.handyflow.platform.clinic.application.internal;

import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.ListQuery;
import za.co.handyflow.platform.shared.LookupProvider;
import za.co.handyflow.platform.shared.TenantId;

import java.util.Set;
import java.util.UUID;

/** Patients to choose from. The hint is the patient number and the date of birth, never the identity number or anything medical. */
@Component
class PatientLookup implements LookupProvider {

    @Override public String kind() { return "patients"; }

    @Override public String module() { return "clinic"; }

    @Override public boolean mayRead(TenantId tenant, Set<String> held, UUID user) { return LookupProvider.any(held, "CLINIC_PATIENT_READ"); }

    @Override public Lookup lookup(TenantId tenant, Set<String> held, UUID user) {
        return new Lookup(ListQuery.of("clinic_patients", tenant).and("r.deleted_at IS NULL").search("r.first_name || ' ' || r.last_name", "r.patient_number", "r.phone")
                        .by("name", ListQuery.Key.text("r.last_name"), ListQuery.Key.text("r.first_name")),
                "r.first_name || ' ' || r.last_name", "concat_ws(' · ', r.patient_number, to_char(r.date_of_birth, 'YYYY-MM-DD'))", "CASE WHEN r.merged_into IS NOT NULL THEN 'MERGED' WHEN r.archived_at IS NOT NULL OR NOT r.active THEN 'ARCHIVED' ELSE 'ACTIVE' END", "r.active AND r.archived_at IS NULL AND r.merged_into IS NULL");
    }
}
