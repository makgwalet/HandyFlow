package za.co.handyflow.platform.recruitmentagency.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyCandidate;
import za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyCandidateRepository;

import java.util.List;

/**
 * Fills in the skill search keys for candidates saved before they existed, once at start-up, in small batches. Harmless to repeat and
 * harmless if two servers start together: it only touches candidates whose key is still empty. Until it finishes, those candidates
 * do not show up in a skill filter (they still show everywhere else).
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class RecAgencySkillKeyBackfill {

    static final int BATCH = 500;

    private final RecAgencyCandidateRepository candidates;
    private final TransactionTemplate tx;

    @EventListener(ApplicationReadyEvent.class)
    public void onReady() {
        try {
            int total = run();
            if (total > 0) log.info("Filled in skill search keys for {} candidates", total);
        } catch (Exception e) {
            log.warn("Skill search key backfill failed; it will be tried again at the next start: {}", e.getMessage());
        }
    }

    /** Returns how many candidates were filled in. */
    int run() {
        int total = 0;
        while (true) {
            Integer done = tx.execute(status -> {
                List<RecAgencyCandidate> batch = candidates.findNeedingSkillsKey(PageRequest.of(0, BATCH));
                for (RecAgencyCandidate c : batch) c.reindexSkills();
                candidates.saveAll(batch);
                return batch.size();
            });
            if (done == null || done == 0) return total;
            total += done;
        }
    }
}
