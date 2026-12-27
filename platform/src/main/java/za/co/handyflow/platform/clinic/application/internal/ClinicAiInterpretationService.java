package za.co.handyflow.platform.clinic.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.AiFeature;
import za.co.handyflow.platform.shared.AiGateway;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Asks outside AI about a laboratory result, through {@link AiGateway}. The prompt holds no name to begin with; the text of a laboratory can hold one, so everything
 * the clinic knows about the patient is handed over to be taken out.
 */
@Component
@RequiredArgsConstructor
public class ClinicAiInterpretationService {

    static final String FEATURE = "CLINIC_LAB";

    @Configuration
    static class Declared {
        @Bean AiFeature clinicLabAi() {
            return new AiFeature(FEATURE, "Help with laboratory results", "clinic", "Writes a draft explanation of a laboratory result for the practitioner, who checks and signs it.",
                    "The name of the laboratory, the time of the sample and the result values. Not the patient's name, identity number or contact details, and not the uploaded file.", "Anthropic", "United States");
        }
    }

    private final AiGateway ai;
    private final JdbcTemplate jdbc;

    /** A draft, or null when the provider is not set up or did not answer. */
    public String interpret(TenantId tenant, UUID resultId, String prompt) {
        return ai.ask(tenant, TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName(), new AiGateway.Question(FEATURE, "LAB_RESULT", resultId, prompt, people(tenant, resultId))).orElse(null);
    }

    private List<String> people(TenantId tenant, UUID resultId) {
        List<String> out = new ArrayList<>();
        jdbc.query("""
                SELECT r.patient_name_raw, p.first_name, p.last_name, p.first_name || ' ' || p.last_name, p.id_number, p.phone, p.email, p.patient_number, p.address, p.emergency_contact_name, p.emergency_contact_phone, r.lab_reference
                  FROM clinic_lab_results r LEFT JOIN clinic_patients p ON p.id = r.patient_id AND p.tenant_id = r.tenant_id WHERE r.id = ? AND r.tenant_id = ?""",
                rs -> { for (int i = 1; i <= 12; i++) if (rs.getString(i) != null) out.add(rs.getString(i)); }, resultId, tenant.getValue());
        return out;
    }
}
