package za.co.handyflow.platform.identity.onboarding;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.HandyFlowException;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Whether HandyFlow may send this person its own news, by channel. Never part of the terms, and no answer means no. Every answer is kept with the words it was given to. */
@Service
@RequiredArgsConstructor
public class MarketingConsents {

    public static final List<String> CHANNELS = List.of("EMAIL", "SMS", "WHATSAPP");
    public enum Source { REGISTRATION, PROFILE }

    private static final Map<String, String> NAMES = Map.of("EMAIL", "email", "SMS", "SMS", "WHATSAPP", "WhatsApp");

    public record Consent(String channel, String wording, boolean granted, Instant since) {}

    private final JdbcTemplate jdbc;

    public static String wording(String channel) { return "HandyFlow may send me news and offers by " + NAMES.get(channel) + "."; }

    @Transactional(readOnly = true)
    public List<Consent> of(UUID userId) {
        Map<String, Consent> out = new LinkedHashMap<>();
        CHANNELS.forEach(c -> out.put(c, new Consent(c, wording(c), false, null)));
        jdbc.query("SELECT DISTINCT ON (channel) channel, granted, recorded_at FROM marketing_consents WHERE user_id = ? ORDER BY channel, recorded_at DESC",
                (rs, i) -> out.put(rs.getString(1), new Consent(rs.getString(1), wording(rs.getString(1)), rs.getBoolean(2), rs.getTimestamp(3).toInstant())), userId);
        return List.copyOf(out.values());
    }

    /** Records only what changes: a box that was never ticked leaves no row. */
    @Transactional
    public void record(UUID tenantId, UUID userId, Map<String, Boolean> answers, Source source) {
        if (answers == null) return;
        if (!CHANNELS.containsAll(answers.keySet())) throw new HandyFlowException("Unknown channel.", HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED");
        for (Consent now : of(userId)) {
            Boolean wanted = answers.get(now.channel());
            if (wanted == null || wanted == now.granted()) continue;
            jdbc.update("INSERT INTO marketing_consents (tenant_id, user_id, channel, granted, wording, source) VALUES (?, ?, ?, ?, ?, ?)", tenantId, userId, now.channel(), wanted, now.wording(), source.name());
        }
    }
}
