package za.co.handyflow.platform.privacy.application;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import za.co.handyflow.platform.shared.AiFeature;
import za.co.handyflow.platform.shared.AiGateway;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ListPage;
import za.co.handyflow.platform.shared.ListPages;
import za.co.handyflow.platform.shared.ListQuery;
import za.co.handyflow.platform.shared.ListRequest;
import za.co.handyflow.platform.shared.PersonScrubber;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Function;

/** See {@link AiGateway}. The switch is read from the database on every question, so switching off works at once. Nothing is cached. */
@Service
public class AiControls implements AiGateway {

    public record Feature(AiFeature about, boolean on, String changedBy, Instant changedAt, long asked30Days) {}

    /** @param removed how many names and numbers were taken out before it was sent */
    public record Call(UUID id, Instant at, String feature, String person, String recordType, UUID recordId, String provider, String model, String outcome, int removed) {}

    private final Map<String, AiFeature> features = new TreeMap<>();
    private final JdbcTemplate jdbc;
    private final TransactionTemplate apart;
    private Function<String, Optional<String>> provider;

    @Autowired(required = false)
    private ListPages pages;

    @Autowired
    public AiControls(List<AiFeature> declared, JdbcTemplate jdbc, PlatformTransactionManager transactions, AnthropicClient client) {
        this(declared, jdbc, transactions, client::ask);
    }

    AiControls(List<AiFeature> declared, JdbcTemplate jdbc, PlatformTransactionManager transactions, Function<String, Optional<String>> provider) {
        declared.forEach(f -> features.put(f.key(), f));
        this.jdbc = jdbc;
        this.provider = provider;
        // The log line stays when the caller's own work fails afterwards: the question was sent all the same.
        apart = new TransactionTemplate(transactions);
        apart.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Override
    public boolean on(TenantId tenant, String feature) {
        return features.containsKey(feature) && jdbc.queryForList("SELECT enabled FROM ai_feature_settings WHERE tenant_id = ? AND feature_key = ?", Boolean.class, tenant.getValue(), feature).contains(true);
    }

    @Override
    @Transactional
    public void turn(TenantId tenant, String feature, boolean on, UUID by, String byName) {
        AiFeature f = known(feature);
        jdbc.update("""
                INSERT INTO ai_feature_settings (tenant_id, feature_key, enabled, changed_by, changed_name) VALUES (?, ?, ?, ?, ?)
                ON CONFLICT (tenant_id, feature_key) DO UPDATE SET enabled = EXCLUDED.enabled, changed_by = EXCLUDED.changed_by, changed_name = EXCLUDED.changed_name, changed_at = now()""", tenant.getValue(), feature, on, by, byName);
        PrivacyLog.write(jdbc, tenant.getValue(), by, byName, on ? "AI_SWITCHED_ON" : "AI_SWITCHED_OFF", "AI_FEATURE", null, f.name(), Map.of("provider", f.provider(), "country", f.country()));
    }

    @Override
    public Optional<String> ask(TenantId tenant, UUID user, String userName, Question q) {
        AiFeature f = known(q.feature());
        if (!on(tenant, q.feature())) {
            log(tenant, user, userName, q, f, "REFUSED", 0, null);
            throw new HandyFlowException(f.name() + " is switched off for your company.", HttpStatus.CONFLICT, "AI_SWITCHED_OFF");
        }
        PersonScrubber.Clean clean = PersonScrubber.clean(q.text(), q.people());
        long from = System.nanoTime();
        Optional<String> said = Optional.empty();
        try { said = provider.apply(clean.text()); }
        finally { log(tenant, user, userName, q, f, said.isPresent() ? "ANSWERED" : "FAILED", clean.removed(), (int) ((System.nanoTime() - from) / 1_000_000)); }
        return said;
    }

    @Transactional(readOnly = true)
    public List<Feature> features(TenantId tenant) {
        record Set(boolean on, String by, Instant at) {}
        Map<String, Set> set = new TreeMap<>();
        jdbc.query("SELECT feature_key, enabled, changed_name, changed_at FROM ai_feature_settings WHERE tenant_id = ?", rs -> { set.put(rs.getString(1), new Set(rs.getBoolean(2), rs.getString(3), rs.getTimestamp(4).toInstant())); }, tenant.getValue());
        Map<String, Long> asked = new TreeMap<>();
        jdbc.query("SELECT feature_key, count(*) FROM ai_call_log WHERE tenant_id = ? AND outcome <> 'REFUSED' AND asked_at > now() - interval '30 days' GROUP BY 1", rs -> { asked.put(rs.getString(1), rs.getLong(2)); }, tenant.getValue());
        return features.values().stream().map(f -> { Set s = set.get(f.key()); return new Feature(f, s != null && s.on(), s == null ? null : s.by(), s == null ? null : s.at(), asked.getOrDefault(f.key(), 0L)); }).toList();
    }

    @Transactional(readOnly = true)
    public ListPage<Call> calls(TenantId tenant, ListRequest ask) {
        return pages.rows(ListQuery.of("ai_call_log", tenant).search("r.user_name", "r.feature_key").newest("askedAt", ListQuery.Key.instant("r.asked_at")), ask,
                "r.id, r.asked_at, r.feature_key, r.user_name, r.record_type, r.record_id, r.provider, r.model, r.outcome, r.removed",
                (rs, i) -> new Call(rs.getObject(1, UUID.class), rs.getTimestamp(2).toInstant(), rs.getString(3), rs.getString(4), rs.getString(5), rs.getObject(6, UUID.class), rs.getString(7), rs.getString(8), rs.getString(9), rs.getInt(10)));
    }

    private void log(TenantId tenant, UUID user, String name, Question q, AiFeature f, String outcome, int removed, Integer millis) {
        apart.executeWithoutResult(t -> jdbc.update("INSERT INTO ai_call_log (tenant_id, feature_key, user_id, user_name, record_type, record_id, provider, model, outcome, removed, millis) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                tenant.getValue(), f.key(), user, name, q.recordType(), q.recordId(), f.provider(), AnthropicClient.MODEL, outcome, removed, millis));
    }

    private AiFeature known(String key) {
        AiFeature f = features.get(key);
        if (f == null) throw new HandyFlowException("There is no AI feature called " + key, HttpStatus.NOT_FOUND, "NOT_FOUND");
        return f;
    }
}
