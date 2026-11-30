package za.co.handyflow.platform.invoicing.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.invoicing.application.internal.NumberingRules.Series;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Year;
import java.util.ArrayList;
import java.util.List;

/** Shows how the company's invoice, quote and credit note numbers look, and lets them change the code, the digits and the next number. */
@Service
@RequiredArgsConstructor
public class NumberingSettingsService {

    private final JdbcTemplate jdbc;

    public record Row(String documentType, String label, String tenantCode, String typeCode, String prefixOverride, int padding, boolean includeYear,
                      long lastUsed, long next, String preview) {}

    @Transactional(readOnly = true)
    public List<Row> view(TenantId tenantId) {
        List<Row> out = new ArrayList<>();
        for (Series s : NumberingRules.SERIES) out.add(row(tenantId, s));
        return out;
    }

    @Transactional
    public Row save(TenantId tenantId, String documentType, String typeCode, int padding, boolean includeYear, Long next, java.util.UUID userId) {
        Series s = NumberingRules.series(documentType).orElseThrow(() -> bad("Unknown document type.", "UNKNOWN_DOCUMENT_TYPE"));
        String code = NumberingRules.cleanTypeCode(typeCode);
        String problem = NumberingRules.typeCodeProblem(code);
        if (problem == null) problem = NumberingRules.paddingProblem(padding);
        if (problem != null) throw bad(problem, "INVALID_NUMBERING");
        if (next != null) {
            long last = lastUsed(tenantId, s);
            problem = NumberingRules.nextProblem(last, next, padding);
            if (problem != null) throw bad(problem, "INVALID_NUMBERING");
        }
        // The prefix override, if the company has one, is kept as it is.
        jdbc.update("""
                INSERT INTO tenant_numbering_config (tenant_id, document_type, type_code, padding, include_year, updated_at) VALUES (?,?,?,?,?,NOW())
                ON CONFLICT (tenant_id, document_type) DO UPDATE SET type_code = EXCLUDED.type_code, padding = EXCLUDED.padding,
                    include_year = EXCLUDED.include_year, updated_at = NOW()
                """, tenantId.getValue(), s.documentType(), code, padding, includeYear);
        if (next != null) {
            // Only ever raises the counter, and only if nobody has taken a number since it was read.
            jdbc.update("""
                    INSERT INTO tenant_number_sequences (tenant_id, sequence_name, last_value, updated_at) VALUES (?,?,?,NOW())
                    ON CONFLICT (tenant_id, sequence_name) DO UPDATE SET last_value = EXCLUDED.last_value, updated_at = NOW()
                    WHERE tenant_number_sequences.last_value < EXCLUDED.last_value
                    """, tenantId.getValue(), s.documentType(), next - 1);
        }
        org.slf4j.LoggerFactory.getLogger(NumberingSettingsService.class)
                .info("Numbering changed tenant={} type={} code={} padding={} year={} next={} by={}", tenantId, documentType, code, padding, includeYear, next, userId);
        return row(tenantId, s);
    }

    private long lastUsed(TenantId tenantId, Series s) {
        List<Long> v = jdbc.queryForList("SELECT last_value FROM tenant_number_sequences WHERE tenant_id = ? AND sequence_name = ?", Long.class, tenantId.getValue(), s.documentType());
        return v.isEmpty() ? 0L : v.get(0);
    }

    private Row row(TenantId tenantId, Series s) {
        String tenantCode = jdbc.queryForList("SELECT document_code FROM tenants WHERE id = ?", String.class, tenantId.getValue()).stream().findFirst().orElse(null);
        var cfg = jdbc.query("SELECT type_code, prefix_override, padding, include_year FROM tenant_numbering_config WHERE tenant_id = ? AND document_type = ?",
                (rs, i) -> new Object[]{rs.getString(1), rs.getString(2), rs.getInt(3), rs.getBoolean(4)}, tenantId.getValue(), s.documentType());
        String typeCode = cfg.isEmpty() || cfg.get(0)[0] == null ? s.defaultTypeCode() : (String) cfg.get(0)[0];
        String override = cfg.isEmpty() ? null : (String) cfg.get(0)[1];
        int padding = cfg.isEmpty() ? NumberingRules.DEFAULT_PADDING : (int) cfg.get(0)[2];
        boolean year = cfg.isEmpty() ? NumberingRules.DEFAULT_INCLUDE_YEAR : (boolean) cfg.get(0)[3];
        long last = lastUsed(tenantId, s);
        String code = tenantCode == null || tenantCode.isBlank() ? "CODE" : tenantCode;
        return new Row(s.documentType(), s.label(), tenantCode, typeCode, override, padding, year, last, last + 1,
                NumberingRules.format(code, typeCode, override, padding, year, Year.now().getValue(), last + 1));
    }

    private static HandyFlowException bad(String m, String code) { return new HandyFlowException(m, HttpStatus.BAD_REQUEST, code); }
}
