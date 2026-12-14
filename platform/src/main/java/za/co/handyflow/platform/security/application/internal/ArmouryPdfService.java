// security/application/internal/ArmouryPdfService.java

package za.co.handyflow.platform.security.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.security.application.internal.documents.SecDocModels.Custody;
import za.co.handyflow.platform.security.application.internal.documents.SecDocModels.Firearm;
import za.co.handyflow.platform.security.application.internal.documents.SecurityDocuments;
import za.co.handyflow.platform.security.domain.model.ArmouryLog;
import za.co.handyflow.platform.security.domain.model.Guard;
import za.co.handyflow.platform.security.domain.repository.GuardRepository;
import za.co.handyflow.platform.security.dto.ArmouryResponse;
import za.co.handyflow.platform.shared.TenantId;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The firearm register and chain of custody for one firearm: register details, licence and loss status, and every
 * issue and return with the guard (and their PSiRA number), the witness, ammunition and condition. The two-person
 * check is shown on every row, because it is the point of the record; returns with rounds missing are marked red.
 *
 * <p>Guards are looked up including those who have since left, so an old entry still shows who held the firearm.
 * Printed through the shared HTML renderer; see {@link SecurityDocuments#firearm}.
 */
@Service
@RequiredArgsConstructor
public class ArmouryPdfService {

    private final SecurityDocumentPrinter printer;
    private final GuardRepository         guardRepository;

    public byte[] chainOfCustodyPdf(ArmouryResponse f, List<ArmouryLog> history, TenantId tenantId) {
        Map<UUID, Optional<Guard>> guards = new HashMap<>();
        List<ArmouryLog> ordered = new ArrayList<>(history);
        ordered.sort(Comparator.comparing(ArmouryLog::getOccurredAt, Comparator.nullsLast(Comparator.naturalOrder())));

        List<Custody> rows = new ArrayList<>();
        for (ArmouryLog log : ordered) {
            Optional<Guard> g = guard(tenantId, log.getGuardId(), guards);
            Optional<Guard> w = guard(tenantId, log.getWitnessedByGuardId(), guards);
            rows.add(new Custody(log.getOccurredAt(), log.getAction().name(),
                    name(log.getGuardId(), g), g.map(Guard::getPsiraNumber).orElse(null),
                    name(log.getWitnessedByGuardId(), w),
                    AmmoRules.label(log.getAmmoCalibre(), log.getAmmoRounds()),
                    log.getAmmoUnaccountedReason(), log.getConditionNotes()));
        }

        String calibre = ordered.stream().map(ArmouryLog::getAmmoCalibre).filter(c -> c != null && !c.isBlank())
                .reduce((a, b) -> b).orElse(f.ammoCalibre());
        Firearm firearm = new Firearm(f.firearmSerial(), f.firearmType(), f.makeModel(), calibre, f.sapsLicenseNumber(),
                f.licenseIssuedAt(), f.licenseExpiry(), f.licenseExpired(), f.status(), f.assignedGuardName(),
                f.lastServiceAt(), f.nextServiceDueAt(), f.sapsCaseNumber(), f.lostReportedAt(), f.sapsReportDueAt(),
                f.sapsReportOverdue(), f.notes());

        return printer.print(SecurityDocuments.firearm(printer.context(tenantId), firearm, rows));
    }

    private Optional<Guard> guard(TenantId tenantId, UUID id, Map<UUID, Optional<Guard>> cache) {
        if (id == null) return Optional.empty();
        return cache.computeIfAbsent(id, k -> guardRepository.findAnyById(tenantId, k));
    }

    private static String name(UUID id, Optional<Guard> g) {
        if (id == null) return null;
        return g.map(Guard::getFullName).orElse("Unknown guard");
    }
}
