package za.co.handyflow.platform.security.domain.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import za.co.handyflow.platform.security.domain.model.DeviceActivationCode;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DeviceActivationCodeRepository extends JpaRepository<DeviceActivationCode, UUID> {

    /** The codes that still work for these guards, held until the transaction ends. The guard has no session yet, so the company is not known: it comes from the guard that is found. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM DeviceActivationCode c WHERE c.guardId IN :guardIds AND c.usedAt IS NULL AND c.expiresAt > :now AND c.failedAttempts < :max ORDER BY c.id")
    List<DeviceActivationCode> lockLive(Collection<UUID> guardIds, Instant now, int max);

    /** For app versions that send the code alone (app.security.guard-activation.old-app-until). */
    @Query("SELECT c FROM DeviceActivationCode c WHERE c.code = :code AND c.usedAt IS NULL AND c.expiresAt > :now AND c.failedAttempts < :max")
    List<DeviceActivationCode> findLiveByCode(String code, Instant now, int max);

    /** Held until the transaction ends, so that one code gives one phone. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM DeviceActivationCode c WHERE c.id = :id")
    Optional<DeviceActivationCode> findToRedeem(UUID id);

    /** Offboarding: a code issued before the guard left must not work afterwards. */
    @Modifying
    @Query("UPDATE DeviceActivationCode c SET c.expiresAt = :now WHERE c.guardId = :guardId AND c.usedAt IS NULL AND c.expiresAt > :now")
    int voidUnusedForGuard(UUID guardId, Instant now);
}
