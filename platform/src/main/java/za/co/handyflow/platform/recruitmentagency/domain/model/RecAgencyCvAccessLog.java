package za.co.handyflow.platform.recruitmentagency.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

/** One line per time a candidate's CV was opened or replaced: who, when, which candidate. Never edited. */
@Entity
@Table(name = "reca_cv_access_log")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RecAgencyCvAccessLog {

    @Id
    private UUID id = UUID.randomUUID();

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "candidate_id", nullable = false)
    private UUID candidateId;

    @Column(name = "action", nullable = false)
    private String action; // DOWNLOADED | UPLOADED

    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "user_name")
    private String userName;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public static RecAgencyCvAccessLog record(UUID tenantId, UUID candidateId, String action, UUID userId, String userName) {
        RecAgencyCvAccessLog l = new RecAgencyCvAccessLog();
        l.tenantId = tenantId;
        l.candidateId = candidateId;
        l.action = action;
        l.userId = userId;
        l.userName = userName;
        l.createdAt = Instant.now();
        return l;
    }
}
