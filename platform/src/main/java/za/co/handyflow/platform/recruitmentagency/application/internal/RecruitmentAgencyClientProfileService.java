package za.co.handyflow.platform.recruitmentagency.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.recruitmentagency.domain.model.*;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyClientScorecardMath.*;
import za.co.handyflow.platform.recruitmentagency.domain.repository.*;
import za.co.handyflow.platform.recruitmentagency.dto.ClientProfileDtos.*;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import java.util.stream.Collectors;

/** The client page: who is there, where they are, what we do for them, how it has gone, and what has passed between us. */
@Service
@RequiredArgsConstructor
public class RecruitmentAgencyClientProfileService {

    private static final ZoneId ZONE = ZoneId.of("Africa/Johannesburg");
    private static final Set<String> INTERVIEW_OR_LATER = Set.of("CLIENT_INTERVIEW", "OFFERED", "PLACED", "COMPLETED", "FAILED_GUARANTEE");
    private static final Set<String> OFFER_OR_LATER = Set.of("OFFERED", "PLACED", "COMPLETED", "FAILED_GUARANTEE");
    private static final Set<String> PLACED_OR_LATER = Set.of("PLACED", "COMPLETED", "FAILED_GUARANTEE");

    private final RecruitmentAgencyService agencyService;
    private final RecAgencyClientRepository clientRepo;
    private final RecAgencyClientContactRepository contactRepo;
    private final RecAgencyClientInteractionRepository interactionRepo;
    private final RecAgencyRequisitionRepository requisitionRepo;
    private final RecAgencyPlacementRepository placementRepo;
    private final RecAgencyPlacementStageHistoryRepository historyRepo;
    private final RecAgencyInvoiceRepository invoiceRepo;

    @Transactional(readOnly = true)
    public ClientProfileResponse profile(TenantId tenantId, UUID clientId) {
        RecAgencyClient client = find(tenantId, clientId);
        List<RecAgencyClientContact> contacts = contactRepo.findForClient(tenantId.getValue(), clientId);
        Map<UUID, String> contactNames = contacts.stream().collect(Collectors.toMap(RecAgencyClientContact::getId, RecAgencyClientContact::getFullName));
        List<RecAgencyClientInteraction> recent = interactionRepo.findForClient(tenantId.getValue(), clientId, PageRequest.of(0, 50));
        return new ClientProfileResponse(
                agencyService.getClient(tenantId, clientId),
                new ClientDetails(client.getPhysicalAddress(), client.getCity(), client.getProvince(), client.getPostalCode(),
                        client.getWebsite(), client.getBusinessFocus(), client.getCompanySize(),
                        client.getPreferredContactMethod(), client.getAccountOwnerName()),
                contacts.stream().map(this::toContact).toList(),
                scorecard(tenantId, client, recent),
                recent.stream().map(i -> toInteraction(i, contactNames)).toList());
    }

    @Transactional
    public void updateDetails(TenantId tenantId, UUID clientId, UpdateClientDetailsRequest req) {
        RecAgencyClient client = find(tenantId, clientId);
        client.updateProfile(req.physicalAddress(), req.city(), req.province(), req.postalCode(), req.website(),
                req.businessFocus(), req.companySize(), req.preferredContactMethod(), req.accountOwnerName(), req.notes());
        clientRepo.save(client);
    }

    @Transactional(readOnly = true)
    public List<ContactResponse> contacts(TenantId tenantId, UUID clientId) {
        find(tenantId, clientId);
        return contactRepo.findForClient(tenantId.getValue(), clientId).stream().map(this::toContact).toList();
    }

    // ── Contacts ──────────────────────────────────────────────────────────────

    @Transactional
    public ContactResponse addContact(TenantId tenantId, UUID clientId, ContactRequest req) {
        find(tenantId, clientId);
        boolean first = contactRepo.findForClient(tenantId.getValue(), clientId).isEmpty();
        boolean primary = req.primary() || first; // the first person added is the main contact
        if (primary) demoteOthers(tenantId, clientId, null);
        RecAgencyClientContact c = RecAgencyClientContact.create(tenantId.getValue(), clientId, req.fullName(), req.jobTitle(),
                req.email(), req.phone(), req.role(), primary, req.receivesInvoices());
        contactRepo.save(c);
        return toContact(c);
    }

    @Transactional
    public ContactResponse updateContact(TenantId tenantId, UUID clientId, UUID contactId, ContactRequest req) {
        RecAgencyClientContact c = findContact(tenantId, clientId, contactId);
        // The main contact stays main until someone else is made main: a client always has one once it has any people.
        boolean primary = req.primary() || c.isMainContact();
        if (primary) demoteOthers(tenantId, clientId, contactId);
        c.apply(req.fullName(), req.jobTitle(), req.email(), req.phone(), req.role(), primary, req.receivesInvoices());
        contactRepo.save(c);
        return toContact(c);
    }

    @Transactional
    public void removeContact(TenantId tenantId, UUID clientId, UUID contactId) {
        RecAgencyClientContact c = findContact(tenantId, clientId, contactId);
        c.remove();
        contactRepo.save(c);
        // Never leave a client with people but no main contact: the next one in the list takes over.
        List<RecAgencyClientContact> left = contactRepo.findForClient(tenantId.getValue(), clientId);
        if (!left.isEmpty() && left.stream().noneMatch(RecAgencyClientContact::isMainContact)) {
            RecAgencyClientContact next = left.get(0);
            next.apply(next.getFullName(), next.getJobTitle(), next.getEmail(), next.getPhone(), next.getRole(), true, next.isReceivesInvoices());
            contactRepo.save(next);
        }
    }

    // ── Communication log ─────────────────────────────────────────────────────

    @Transactional
    public InteractionResponse logInteraction(TenantId tenantId, UUID clientId, InteractionRequest req, UUID userId, String userName) {
        find(tenantId, clientId);
        String contactName = null;
        if (req.contactId() != null) contactName = findContact(tenantId, clientId, req.contactId()).getFullName();
        RecAgencyClientInteraction i = RecAgencyClientInteraction.create(tenantId.getValue(), clientId, req.contactId(),
                req.kind(), req.summary(), req.occurredAt(), req.followUpOn(), userId, userName);
        interactionRepo.save(i);
        return toInteraction(i, contactName == null ? Map.of() : Map.of(req.contactId(), contactName));
    }

    @Transactional(readOnly = true)
    public List<InteractionResponse> interactions(TenantId tenantId, UUID clientId) {
        find(tenantId, clientId);
        Map<UUID, String> names = contactRepo.findForClient(tenantId.getValue(), clientId).stream()
                .collect(Collectors.toMap(RecAgencyClientContact::getId, RecAgencyClientContact::getFullName));
        return interactionRepo.findForClient(tenantId.getValue(), clientId, PageRequest.of(0, 200)).stream()
                .map(i -> toInteraction(i, names)).toList();
    }

    // ── Scorecard ─────────────────────────────────────────────────────────────

    private Scorecard scorecard(TenantId tenantId, RecAgencyClient client, List<RecAgencyClientInteraction> recent) {
        UUID tenant = tenantId.getValue();
        UUID clientId = client.getId();
        LocalDate today = LocalDate.now(ZONE);

        List<RecAgencyPlacement> placements = placementRepo.findAllForTenant(tenant).stream()
                .filter(p -> clientId.equals(p.getClientId())).toList();
        Map<UUID, List<RecAgencyPlacementStageHistory>> history = placements.isEmpty() ? Map.of()
                : historyRepo.findForPlacements(placements.stream().map(RecAgencyPlacement::getId).toList()).stream()
                        .collect(Collectors.groupingBy(RecAgencyPlacementStageHistory::getPlacementId));

        // First placement date per role, for time to fill.
        Map<UUID, LocalDate> firstPlaced = new HashMap<>();
        for (RecAgencyPlacement p : placements) {
            if (p.getPlacedAt() == null) continue;
            LocalDate d = p.getPlacedAt().atZone(ZONE).toLocalDate();
            firstPlaced.merge(p.getRequisitionId(), d, (a, b) -> a.isBefore(b) ? a : b);
        }
        List<RoleFact> roles = requisitionRepo.findAllForTenant(tenant).stream()
                .filter(r -> clientId.equals(r.getClientId()))
                .map(r -> new RoleFact(r.getStatus(), r.getCreatedAt().atZone(ZONE).toLocalDate(), firstPlaced.get(r.getId())))
                .toList();

        List<SubmissionFact> submissions = new ArrayList<>();
        for (RecAgencyPlacement p : placements) {
            List<RecAgencyPlacementStageHistory> h = history.getOrDefault(p.getId(), List.of());
            Set<String> reached = new HashSet<>();
            reached.add(p.getStage());
            h.forEach(x -> reached.add(x.getToStage()));
            String rejectionReason = h.stream().filter(x -> "REJECTED_BY_CLIENT".equals(x.getToStage()))
                    .map(RecAgencyPlacementStageHistory::getNotes).filter(Objects::nonNull).reduce((a, b) -> b).orElse(null);
            submissions.add(new SubmissionFact(
                    reached.stream().anyMatch(INTERVIEW_OR_LATER::contains),
                    reached.stream().anyMatch(OFFER_OR_LATER::contains),
                    reached.stream().anyMatch(PLACED_OR_LATER::contains),
                    reached.contains("FAILED_GUARANTEE"),
                    reached.contains("REJECTED_BY_CLIENT"),
                    rejectionReason));
        }

        List<InvoiceFact> invoices = invoiceRepo.findAllForTenant(tenant).stream()
                .filter(i -> clientId.equals(i.getClientId()))
                .map(i -> new InvoiceFact(i.getTotal(), i.getCreditedAmount(), i.getAmountPaid(), i.getInvoiceDate(), i.getDueDate(),
                        i.getPaidAt() == null ? null : i.getPaidAt().atZone(ZONE).toLocalDate(), i.getStatus()))
                .toList();

        LocalDate lastContact = recent.stream().map(i -> i.getOccurredAt().atZone(ZONE).toLocalDate()).max(Comparator.naturalOrder()).orElse(null);
        int followUps = recent.isEmpty() ? 0
                : (recent.get(0).getFollowUpOn() != null && !recent.get(0).getFollowUpOn().isAfter(today) ? 1 : 0);
        return RecAgencyClientScorecardMath.compute(today, client.getOnboardedAt(), roles, submissions, invoices, lastContact, followUps);
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    private void demoteOthers(TenantId tenantId, UUID clientId, UUID except) {
        for (RecAgencyClientContact other : contactRepo.findForClient(tenantId.getValue(), clientId)) {
            if (other.isMainContact() && !other.getId().equals(except)) {
                other.demoteFromPrimary();
                contactRepo.saveAndFlush(other); // flush now so the one-main-contact index never sees two
            }
        }
    }

    private RecAgencyClient find(TenantId tenantId, UUID id) {
        return clientRepo.findActiveById(tenantId.getValue(), id)
                .orElseThrow(() -> new ResourceNotFoundException("AgencyClient", id.toString()));
    }

    private RecAgencyClientContact findContact(TenantId tenantId, UUID clientId, UUID id) {
        return contactRepo.findForClientById(tenantId.getValue(), clientId, id)
                .orElseThrow(() -> new ResourceNotFoundException("ClientContact", id.toString()));
    }

    private ContactResponse toContact(RecAgencyClientContact c) {
        return new ContactResponse(c.getId(), c.getFullName(), c.getJobTitle(), c.getEmail(), c.getPhone(),
                c.getRole(), c.isMainContact(), c.isReceivesInvoices());
    }

    private InteractionResponse toInteraction(RecAgencyClientInteraction i, Map<UUID, String> names) {
        return new InteractionResponse(i.getId(), i.getContactId(), i.getContactId() == null ? null : names.get(i.getContactId()),
                i.getKind(), i.getSummary(), i.getOccurredAt(), i.getFollowUpOn(), i.getCreatedByName());
    }
}
