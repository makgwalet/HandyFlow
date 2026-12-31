package za.co.handyflow.platform.security.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.security.domain.model.DeviceActivationCode;
import za.co.handyflow.platform.security.domain.model.Guard;
import za.co.handyflow.platform.security.domain.repository.DeviceActivationCodeRepository;
import za.co.handyflow.platform.security.domain.repository.GuardRepository;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Compares an activation code with the live codes of the guard it is meant for, and counts a wrong one. In a transaction of its own: the refusal that follows rolls back everything
 * else, and the count has to stay.
 */
@Slf4j
@Component
@RequiredArgsConstructor
class DeviceActivationAttempts {

    /** @param codeId the code that fits, or null. @param locked codes that this wrong try has used up */
    public record Result(UUID codeId, List<DeviceActivationCode> locked) {}

    private final GuardRepository guards;
    private final DeviceActivationCodeRepository codes;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Result attempt(String code, String phoneOrEmployeeCode) {
        Instant now = Instant.now();
        List<UUID> who = guardsWith(phoneOrEmployeeCode).stream().map(Guard::getId).toList();
        // Locked, so that ten tries at the same moment are ten tries and not one.
        List<DeviceActivationCode> live = who.isEmpty() ? List.of() : codes.lockLive(who, now, DeviceActivationCode.MAX_FAILURES);
        UUID fits = null;
        for (DeviceActivationCode c : live) if (same(c.getCode(), code)) fits = c.getId();
        if (fits != null) return new Result(fits, List.of());

        List<DeviceActivationCode> locked = new ArrayList<>();
        for (DeviceActivationCode c : live) {
            if (c.recordFailure()) locked.add(c);
            codes.save(c);
        }
        return new Result(null, locked);
    }

    /** A guard who works for two companies has the same phone at both, so a phone can mean more than one. */
    private List<Guard> guardsWith(String phoneOrEmployeeCode) {
        String id = phoneOrEmployeeCode.trim();
        List<Guard> found = new ArrayList<>(guards.findAllActiveByPhone(id));
        String digits = id.replaceAll("[\\s-]", "");
        if (found.isEmpty() && !digits.equals(id)) found.addAll(guards.findAllActiveByPhone(digits));
        guards.findActiveByEmployeeCode(id.toUpperCase(java.util.Locale.ROOT)).filter(g -> found.stream().noneMatch(f -> f.getId().equals(g.getId()))).ifPresent(found::add);
        return found;
    }

    static boolean same(String a, String b) { return MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8)); }
}
