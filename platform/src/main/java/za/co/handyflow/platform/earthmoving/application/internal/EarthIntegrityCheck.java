package za.co.handyflow.platform.earthmoving.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.earthmoving.domain.model.IntegrityRules;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * At start-up, checks that the database guards Earthmoving relies on exist. A missing one is logged as an error; set
 * {@code earthmoving.require-integrity-constraints=true} to refuse to start instead.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class EarthIntegrityCheck {
    private final JdbcTemplate jdbc;

    @Value("${earthmoving.require-integrity-constraints:false}")
    private boolean required;

    @EventListener(ApplicationReadyEvent.class)
    public void onReady() {
        List<String> problems = check();
        if (problems.isEmpty()) return;
        problems.forEach(p -> log.error("[Earthmoving] {}", p));
        if (required) throw new IllegalStateException("Earthmoving database guards are missing: " + String.join(" ", problems));
    }

    /** What is missing, or an empty list. A database that cannot be read reports nothing rather than blocking start-up. */
    public List<String> check() {
        try {
            Set<String> present = new HashSet<>(jdbc.queryForList("SELECT conname FROM pg_constraint", String.class));
            present.addAll(jdbc.queryForList("SELECT indexname FROM pg_indexes", String.class));
            return IntegrityRules.missing(present);
        } catch (RuntimeException e) {
            log.warn("[Earthmoving] Could not check the database guards: {}", e.getMessage());
            return List.of();
        }
    }
}
