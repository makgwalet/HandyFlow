package za.co.handyflow.platform.recruitmentagency.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyClient;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyClientAgreement;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyFeeRules;
import za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyClientAgreementRepository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** Works out the fee and guarantee for a placement from the client's agreement in force, the client's override, or the agency default. */
@Component
@RequiredArgsConstructor
public class RecAgencyFeeResolver {

    private final RecAgencyClientAgreementRepository agreementRepo;

    @Transactional(readOnly = true)
    public RecAgencyFeeRules.Resolved resolve(UUID tenantId, RecAgencyClient client, BigDecimal agencyDefaultPct) {
        LocalDate today = LocalDate.now();
        // Newest first; the first agreement in force that actually sets a fee or a guarantee is the one relied on.
        RecAgencyClientAgreement agreement = agreementRepo.findForClient(tenantId, client.getId()).stream()
                .filter(a -> a.isInForce(today) && (a.getFeePct() != null || a.getGuaranteeDays() != null))
                .findFirst().orElse(null);
        return RecAgencyFeeRules.resolve(
                agreement != null ? agreement.getId() : null,
                agreement != null ? agreement.getFeePct() : null,
                agreement != null ? agreement.getGuaranteeDays() : null,
                client.getPlacementFeePct(), client.getGuaranteePeriodDays(), agencyDefaultPct);
    }

    /** Payment terms (days) of the newest agreement in force for the client that sets them, or null when none does. */
    @Transactional(readOnly = true)
    public Integer paymentTermsDays(UUID tenantId, UUID clientId, LocalDate on) {
        return agreementRepo.findForClient(tenantId, clientId).stream()
                .filter(a -> a.isInForce(on) && a.getPaymentTermsDays() != null)
                .map(RecAgencyClientAgreement::getPaymentTermsDays).findFirst().orElse(null);
    }
}
