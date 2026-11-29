package za.co.handyflow.platform.accounting.application.internal;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.accounting.domain.rules.Vat201Rules;

import java.util.UUID;

/**
 * Keeps what a VAT period holds as JSON: the entries the preparer made for the VAT201 boxes, and the return as it was when
 * it was attached. Plain JDBC so the period entity stays free of JSON column mapping.
 */
@Component
@RequiredArgsConstructor
public class VatReturnStore {

    static final String READ_ENTRIES = "SELECT vat201_entries::text FROM acc_vat_periods WHERE id = ? AND tenant_id = ?";
    static final String WRITE_ENTRIES = "UPDATE acc_vat_periods SET vat201_entries = ?::jsonb, updated_at = now() WHERE id = ? AND tenant_id = ?";
    static final String WRITE_SNAPSHOT = "UPDATE acc_vat_periods SET vat201_snapshot = ?::jsonb, updated_at = now() WHERE id = ? AND tenant_id = ?";
    static final String CLEAR_SNAPSHOT = "UPDATE acc_vat_periods SET vat201_snapshot = NULL, updated_at = now() WHERE id = ? AND tenant_id = ?";
    static final String LOCK_PERIOD = "SELECT status FROM acc_vat_periods WHERE id = ? AND tenant_id = ? FOR UPDATE";

    private static final ObjectMapper JSON = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)
            .configure(JsonGenerator.Feature.WRITE_BIGDECIMAL_AS_PLAIN, true)
            .findAndRegisterModules();

    private final JdbcTemplate jdbc;

    /** Takes the period's row lock, so two people attaching, closing or reopening the same period are done one at a time. */
    public void lock(UUID tenantId, UUID periodId) {
        jdbc.query(LOCK_PERIOD, rs -> { }, periodId, tenantId);
    }

    public Vat201Rules.Entries entries(UUID tenantId, UUID periodId) {
        String text = jdbc.query(READ_ENTRIES, rs -> rs.next() ? rs.getString(1) : null, periodId, tenantId);
        if (text == null || text.isBlank()) return Vat201Rules.Entries.empty();
        try {
            return JSON.readValue(text, Vat201Rules.Entries.class);
        } catch (Exception e) {
            throw new IllegalStateException("The VAT201 entries saved for this period could not be read", e);
        }
    }

    public void saveEntries(UUID tenantId, UUID periodId, Vat201Rules.Entries entries) {
        jdbc.update(WRITE_ENTRIES, write(entries), periodId, tenantId);
    }

    public void saveSnapshot(UUID tenantId, UUID periodId, Object snapshot) {
        jdbc.update(WRITE_SNAPSHOT, write(snapshot), periodId, tenantId);
    }

    public void clearSnapshot(UUID tenantId, UUID periodId) {
        jdbc.update(CLEAR_SNAPSHOT, periodId, tenantId);
    }

    private static String write(Object value) {
        try {
            return JSON.writeValueAsString(value);
        } catch (Exception e) {
            throw new IllegalStateException("The VAT201 could not be saved", e);
        }
    }
}
