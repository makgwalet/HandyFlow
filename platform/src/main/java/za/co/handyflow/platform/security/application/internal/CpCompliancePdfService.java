// security/application/internal/CpCompliancePdfService.java

package za.co.handyflow.platform.security.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.security.application.internal.documents.SecDocModels;
import za.co.handyflow.platform.security.application.internal.documents.SecurityDocuments;
import za.co.handyflow.platform.security.domain.model.DeclinedPrincipal;
import za.co.handyflow.platform.security.domain.model.Principal;
import za.co.handyflow.platform.security.domain.model.PrincipalVetting;
import za.co.handyflow.platform.security.domain.repository.DeclinedPrincipalRepository;
import za.co.handyflow.platform.security.domain.repository.PrincipalRepository;
import za.co.handyflow.platform.security.domain.repository.PrincipalVettingRepository;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * The close protection vetting record for one principal: what was checked, the results, when each is due for review
 * (overdue reviews flagged), and whether an engagement was declined. Marked RESTRICTED.
 *
 * <p>Deliberately leaves out {@code Principal.medicalNotes}, {@code Principal.knownThreats} and
 * {@code DeclinedPrincipal.encryptedDetail}: this is a compliance record that gets printed and filed, not a principal
 * dossier, so it carries only that a check was done, its result and dates, and a declination's date and stated reason.
 * The page says so. Printed through the shared HTML renderer; see {@link SecurityDocuments#cpVetting}.
 */
@Service
@RequiredArgsConstructor
public class CpCompliancePdfService {

    private final SecurityDocumentPrinter     printer;
    private final PrincipalRepository         principalRepository;
    private final PrincipalVettingRepository  vettingRepository;
    private final DeclinedPrincipalRepository declinedRepository;

    public byte[] vettingCompliancePdf(TenantId tenantId, UUID principalId) {
        Principal principal = principalRepository.findByTenantAndId(tenantId, principalId)
                .orElseThrow(() -> new ResourceNotFoundException("Principal", principalId.toString()));
        List<PrincipalVetting> history = new ArrayList<>(vettingRepository.findByPrincipal(tenantId, principalId));
        history.sort(Comparator.comparing(PrincipalVetting::getConductedAt, Comparator.nullsLast(Comparator.reverseOrder())));
        DeclinedPrincipal declined = declinedRepository.findByTenantIdAndPrincipalId(tenantId, principalId).orElse(null);

        SecDocModels.Principal p = new SecDocModels.Principal(principal.getFullName(), principal.getAliasCodename(),
                principal.getThreatLevel() == null ? null : principal.getThreatLevel().name(), principal.getVettingStatus(), principal.isActive());
        List<SecDocModels.Vetting> checks = history.stream().map(v -> new SecDocModels.Vetting(
                v.getVettingType() == null ? null : v.getVettingType().name(), v.getResult() == null ? null : v.getResult().name(),
                v.getConductedBy(), v.getConductedAt(), v.getNextReviewAt(), v.getReportRef())).toList();
        SecDocModels.Declined d = declined == null ? null : new SecDocModels.Declined(declined.getDeclinedAt(), declined.getReason());

        return printer.print(SecurityDocuments.cpVetting(printer.context(tenantId), p, checks, d));
    }
}
