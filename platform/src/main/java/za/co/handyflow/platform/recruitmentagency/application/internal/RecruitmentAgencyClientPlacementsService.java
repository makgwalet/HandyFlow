package za.co.handyflow.platform.recruitmentagency.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyCandidate;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyInvoice;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyPlacement;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyRequisition;
import za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyCandidateRepository;
import za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyClientRepository;
import za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyInvoiceRepository;
import za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyPlacementRepository;
import za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyRequisitionRepository;
import za.co.handyflow.platform.recruitmentagency.dto.ClientPlacementDtos.ClientPlacementRow;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/** Everyone put forward to a client, with the role, the stage and the invoice, for the Placements tab on the client page. */
@Service
@RequiredArgsConstructor
public class RecruitmentAgencyClientPlacementsService {

    private final RecAgencyClientRepository clientRepo;
    private final RecAgencyPlacementRepository placementRepo;
    private final RecAgencyRequisitionRepository requisitionRepo;
    private final RecAgencyCandidateRepository candidateRepo;
    private final RecAgencyInvoiceRepository invoiceRepo;

    @Transactional(readOnly = true)
    public List<ClientPlacementRow> forClient(TenantId tenantId, UUID clientId) {
        UUID tenant = tenantId.getValue();
        clientRepo.findActiveById(tenant, clientId)
                .orElseThrow(() -> new ResourceNotFoundException("AgencyClient", clientId.toString()));

        List<RecAgencyPlacement> placements = placementRepo.findAllForTenant(tenant).stream()
                .filter(p -> clientId.equals(p.getClientId()))
                .sorted(Comparator.comparing(RecAgencyPlacement::getCreatedAt).reversed())
                .toList();
        if (placements.isEmpty()) return List.of();

        Map<UUID, String> roleTitles = requisitionRepo.findAllForTenant(tenant).stream()
                .filter(r -> clientId.equals(r.getClientId()))
                .collect(Collectors.toMap(RecAgencyRequisition::getId, RecAgencyRequisition::getTitle, (a, b) -> a));
        Map<UUID, RecAgencyInvoice> invoiceByPlacement = invoiceRepo.findAllForTenant(tenant).stream()
                .filter(i -> clientId.equals(i.getClientId()) && i.getPlacementId() != null)
                .collect(Collectors.toMap(RecAgencyInvoice::getPlacementId, i -> i, (a, b) -> a));
        Map<UUID, String> names = new HashMap<>();
        for (RecAgencyPlacement p : placements) {
            names.computeIfAbsent(p.getCandidateId(), id -> candidateRepo.findByTenantAndId(tenant, id)
                    .map(RecAgencyCandidate::getFullName).orElse("Removed candidate"));
        }

        return placements.stream().map(p -> {
            RecAgencyInvoice inv = invoiceByPlacement.get(p.getId());
            return new ClientPlacementRow(p.getId(), p.getRequisitionId(), roleTitles.getOrDefault(p.getRequisitionId(), "Role"),
                    p.getCandidateId(), names.get(p.getCandidateId()), p.getStage(), p.getOfferedSalary(),
                    p.getPlacementFeeAmount(), p.getPlacedAt(), p.getGuaranteeEndsAt(),
                    inv == null ? null : inv.getId(), inv == null ? null : inv.getInvoiceNumber(),
                    inv == null ? null : inv.getStatus(), inv == null ? null : inv.getTotal(), outstanding(inv));
        }).toList();
    }

    /** What the client still owes on the invoice: total less credit notes less payments, never below zero. */
    static BigDecimal outstanding(RecAgencyInvoice inv) {
        if (inv == null || inv.getTotal() == null) return null;
        BigDecimal credited = inv.getCreditedAmount() == null ? BigDecimal.ZERO : inv.getCreditedAmount();
        BigDecimal paid = inv.getAmountPaid() == null ? BigDecimal.ZERO : inv.getAmountPaid();
        return inv.getTotal().subtract(credited).subtract(paid).max(BigDecimal.ZERO);
    }
}
