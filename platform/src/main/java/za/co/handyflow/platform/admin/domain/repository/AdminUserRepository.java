package za.co.handyflow.platform.admin.domain.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import za.co.handyflow.platform.admin.domain.model.AdminUser;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface AdminUserRepository extends JpaRepository<AdminUser, UUID> {
    Optional<AdminUser> findByEmail(String email);
    boolean existsByEmail(String email);
    boolean existsByActiveTrue();

    /** Stores a new, unconfirmed secret only while two-factor is still off, so a late request can never switch it off again. Returns 0 when it is on. */
    @Modifying(clearAutomatically = true)
    @Query("UPDATE AdminUser a SET a.totpSecret = :secret, a.updatedAt = :now WHERE a.id = :id AND a.totpEnabled = false")
    int storePendingTotpSecret(@Param("id") UUID id, @Param("secret") String secret, @Param("now") Instant now);
}
