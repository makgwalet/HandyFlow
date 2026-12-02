package za.co.handyflow.platform.desk.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.UUID;

/** Read-only mapping of the access list of a confidential ticket, for ticket queries. Edited through DeskAccessService (SQL). */
@Entity
@Table(name = "desk_ticket_access")
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class DeskTicketAccess {
    @Id private UUID id;
    @Column(name = "ticket_id", nullable = false, insertable = false, updatable = false) private UUID ticketId;
    @Column(name = "user_id",   nullable = false, insertable = false, updatable = false) private UUID userId;
}
