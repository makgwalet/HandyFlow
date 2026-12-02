package za.co.handyflow.platform.desk.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.UUID;

/** Read-only mapping used so ticket queries can ask "is this person in the ticket's team". Teams are edited through DeskAccessService (SQL). */
@Entity
@Table(name = "desk_team_members")
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class DeskTeamMember {
    @Id private UUID id;
    @Column(name = "tenant_id", nullable = false, insertable = false, updatable = false) private UUID tenantId;
    @Column(name = "team_id",   nullable = false, insertable = false, updatable = false) private UUID teamId;
    @Column(name = "user_id",   nullable = false, insertable = false, updatable = false) private UUID userId;
}
