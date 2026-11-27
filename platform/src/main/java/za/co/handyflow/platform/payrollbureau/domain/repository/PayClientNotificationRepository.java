package za.co.handyflow.platform.payrollbureau.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.payrollbureau.domain.model.PayClientNotification;

import java.util.UUID;

public interface PayClientNotificationRepository extends JpaRepository<PayClientNotification, UUID> {

    @Query("""
        SELECT COUNT(n) > 0 FROM PayClientNotification n
        WHERE n.payClientId = :clientId AND n.eventType = :eventType AND n.refKey = :refKey AND n.recipientEmail = :email
    """)
    boolean alreadySent(@Param("clientId") UUID clientId, @Param("eventType") String eventType,
                        @Param("refKey") String refKey, @Param("email") String email);
}
