package za.co.handyflow.platform.agriculture.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.agriculture.domain.model.AgCropCycle;
import za.co.handyflow.platform.agriculture.domain.model.AgGroup;
import za.co.handyflow.platform.agriculture.domain.model.AgJobCard;
import za.co.handyflow.platform.agriculture.domain.model.AgJobCardItem;
import za.co.handyflow.platform.agriculture.domain.model.AgJobCardTime;
import za.co.handyflow.platform.agriculture.domain.repository.AgCropCycleRepository;
import za.co.handyflow.platform.agriculture.domain.repository.AgGroupRepository;
import za.co.handyflow.platform.agriculture.domain.repository.AgJobCardItemRepository;
import za.co.handyflow.platform.agriculture.domain.repository.AgJobCardRepository;
import za.co.handyflow.platform.agriculture.domain.repository.AgJobCardTimeRepository;
import za.co.handyflow.platform.agriculture.domain.rules.AgFarmAccessRules;
import za.co.handyflow.platform.agriculture.domain.rules.AgFarmAccessRules.Scope;
import za.co.handyflow.platform.agriculture.domain.rules.AgJobCardRules;
import za.co.handyflow.platform.agriculture.domain.rules.AgJobCardRules.Action;
import za.co.handyflow.platform.agriculture.domain.rules.AgReferenceRules;
import za.co.handyflow.platform.agriculture.dto.JobCardRequests;
import za.co.handyflow.platform.agriculture.dto.JobCardResponse;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.SeparationOfDutiesChecker;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Job cards: farm work given to a worker, with a checklist, hours and photos, handed in and approved by a supervisor.
 * Rules: {@link AgJobCardRules}. Who may see which card: a supervisor (AGRICULTURE_TASK_MANAGE) sees every card of the farms they may
 * use; anyone else sees only the cards given to them, and another worker's card answers "not found". The farm itself is checked by
 * the Agriculture farm-access guard from the URL. See docs/agriculture/AGRICULTURE-JOB-CARDS-2026-12-26.md.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AgJobCardService {

    /** Who is asking. {@code manager} means they hold AGRICULTURE_TASK_MANAGE. */
    public record Caller(UUID id, String name, boolean manager) {}

    public static final String ENTITY_TYPE = "AgJobCard";
    static final String APPROVE_PERMISSION = "AGRICULTURE_TASK_MANAGE";
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Africa/Johannesburg");
    /** A list never needs an empty id list (an empty IN () is not portable); this id matches nothing. */
    private static final UUID NO_ID = new UUID(0L, 0L);

    private final AgJobCardRepository cards;
    private final AgJobCardItemRepository items;
    private final AgJobCardTimeRepository times;
    private final AgReferenceChecker references;
    private final AgGroupRepository groups;
    private final AgCropCycleRepository cropCycles;
    private final AgFarmAccessService farmAccess;
    private final SeparationOfDutiesChecker separation;
    private final JdbcTemplate jdbc;

    // ── reading ──────────────────────────────────────────────────────────

    /**
     * The cards a person may see. {@code farmId} narrows to one farm (a farm the person may not use answers "not found"); without it a
     * person limited to certain farms gets those farms only. A person who is not a supervisor gets only their own cards.
     */
    @Transactional(readOnly = true)
    public Page<JobCardResponse> list(TenantId tenantId, Caller caller, UUID farmId, String status, boolean mineOnly, Pageable pageable) {
        Scope scope = farmAccess.currentScope();
        if (farmId != null && !AgFarmAccessRules.canUse(scope, farmId)) throw new ResourceNotFoundException("Farm", farmId.toString());
        boolean allFarms = farmId == null && !scope.restricted();
        Collection<UUID> farmIds = farmId != null ? List.of(farmId) : scope.farmIds().isEmpty() ? List.of(NO_ID) : scope.farmIds();
        boolean everyone = caller.manager() && !mineOnly;
        Page<AgJobCard> page = cards.search(tenantId, AgJobCardRules.statusFilter(status), everyone,
                everyone ? NO_ID : orNone(caller.id()), allFarms, farmIds, pageable);
        Map<UUID, Counts> n = counts(tenantId, page.getContent());
        return page.map(c -> toResponse(c, List.of(), List.of(), n.get(c.getId())));
    }

    @Transactional(readOnly = true)
    public JobCardResponse get(TenantId tenantId, Caller caller, UUID id) {
        return full(tenantId, visible(tenantId, caller, id));
    }

    // ── creating and changing what the card says ─────────────────────────

    @Transactional
    public JobCardResponse create(TenantId tenantId, Caller caller, UUID farmId, JobCardRequests.Create req) {
        references.requireActiveFarm(tenantId, farmId);
        checkLinks(tenantId, farmId, req.productionAreaId(), req.groupId(), req.cropCycleId());
        AgJobCard card = AgJobCard.create(tenantId, farmId, req.title(), req.instructions(), req.taskType(), req.priority(),
                req.dueDate(), req.productionAreaId(), req.groupId(), req.cropCycleId());
        if (req.checklist() != null) AgJobCardRules.requireRoomForItem(Math.max(0, req.checklist().size() - 1));
        if (req.assignedTo() != null) {
            Person p = person(tenantId, req.assignedTo(), farmId);
            card.assign(p.id(), p.name());
        }
        cards.save(card);
        if (req.checklist() != null) {
            int position = 1;
            for (String text : req.checklist()) {
                if (text == null || text.isBlank()) continue;
                items.save(AgJobCardItem.create(tenantId, card.getId(), position++, text));
            }
        }
        log.info("Job card created id={} farm={} tenant={} assigned={}", card.getId(), farmId, tenantId.getValue(), card.getAssignedTo() != null);
        return full(tenantId, card);
    }

    @Transactional
    public JobCardResponse update(TenantId tenantId, Caller caller, UUID id, JobCardRequests.Update req) {
        AgJobCard card = visible(tenantId, caller, id);
        checkLinks(tenantId, card.getFarmId(), req.productionAreaId(), req.groupId(), req.cropCycleId());
        card.edit(req.title(), req.instructions(), req.taskType(), req.priority(), req.dueDate(),
                req.productionAreaId(), req.groupId(), req.cropCycleId());
        return full(tenantId, card);
    }

    @Transactional
    public JobCardResponse assign(TenantId tenantId, Caller caller, UUID id, UUID userId) {
        AgJobCard card = visible(tenantId, caller, id);
        Person p = person(tenantId, userId, card.getFarmId());
        card.assign(p.id(), p.name());
        log.info("Job card assigned id={} tenant={}", id, tenantId.getValue());
        return full(tenantId, card);
    }

    @Transactional
    public JobCardResponse cancel(TenantId tenantId, Caller caller, UUID id, String reason) {
        AgJobCard card = visible(tenantId, caller, id);
        card.cancel(reason);
        log.info("Job card cancelled id={} tenant={}", id, tenantId.getValue());
        return full(tenantId, card);
    }

    // ── working the card ─────────────────────────────────────────────────

    @Transactional
    public JobCardResponse start(TenantId tenantId, Caller caller, UUID id) {
        AgJobCard card = forWork(tenantId, caller, id);
        card.start();
        return full(tenantId, card);
    }

    @Transactional
    public JobCardResponse submit(TenantId tenantId, Caller caller, UUID id, String note) {
        AgJobCard card = forWork(tenantId, caller, id);
        if (card.getAssignedTo() == null) throw new IllegalStateException("Give the card to someone before it is handed in");
        card.submit(note);
        log.info("Job card handed in id={} tenant={}", id, tenantId.getValue());
        return full(tenantId, card);
    }

    @Transactional
    public JobCardResponse tick(TenantId tenantId, Caller caller, UUID id, UUID itemId, boolean done) {
        AgJobCard card = forWork(tenantId, caller, id);
        AgJobCardRules.require(card.getStatus(), Action.TICK_ITEM);
        AgJobCardItem item = items.findByCardAndId(tenantId, id, itemId)
                .orElseThrow(() -> new ResourceNotFoundException("JobCardItem", itemId.toString()));
        item.setDone(done, caller.id(), caller.name());
        return full(tenantId, card);
    }

    @Transactional
    public JobCardResponse addTime(TenantId tenantId, Caller caller, UUID id, JobCardRequests.AddTime req) {
        AgJobCard card = forWork(tenantId, caller, id);
        AgJobCardRules.require(card.getStatus(), Action.ADD_TIME);
        LocalDate today = LocalDate.now(BUSINESS_ZONE);
        AgJobCardRules.requireWorkDate(req.workDate(), today, card.getCreatedAt().atZone(BUSINESS_ZONE).toLocalDate());
        times.save(AgJobCardTime.create(tenantId, id, caller.id(), caller.name(), req.workDate(), req.hours(), req.note()));
        return full(tenantId, card);
    }

    @Transactional
    public JobCardResponse removeTime(TenantId tenantId, Caller caller, UUID id, UUID timeId) {
        AgJobCard card = forWork(tenantId, caller, id);
        AgJobCardRules.require(card.getStatus(), Action.REMOVE_TIME);
        AgJobCardTime line = times.findByCardAndId(tenantId, id, timeId)
                .orElseThrow(() -> new ResourceNotFoundException("JobCardTime", timeId.toString()));
        if (!caller.manager() && !java.util.Objects.equals(line.getWorkerId(), caller.id()))
            throw new ResourceNotFoundException("JobCardTime", timeId.toString());
        times.delete(line);
        log.info("Job card hours removed card={} tenant={}", id, tenantId.getValue());
        return full(tenantId, card);
    }

    @Transactional
    public JobCardResponse addItem(TenantId tenantId, Caller caller, UUID id, String text) {
        AgJobCard card = visible(tenantId, caller, id);
        AgJobCardRules.require(card.getStatus(), Action.ADD_ITEM);
        long existing = items.countForCard(tenantId, id);
        AgJobCardRules.requireRoomForItem((int) existing);
        items.save(AgJobCardItem.create(tenantId, id, (int) existing + 1, text));
        return full(tenantId, card);
    }

    // ── the supervisor's decision ────────────────────────────────────────

    /** Approves a handed-in card. The person who did the work cannot approve it, unless nobody else holds the right (then it is recorded). */
    @Transactional
    public JobCardResponse approve(TenantId tenantId, Caller caller, UUID id) {
        AgJobCard card = visible(tenantId, caller, id);
        AgJobCardRules.require(card.getStatus(), Action.APPROVE);
        separation.require(tenantId, APPROVE_PERMISSION, card.getAssignedTo(), caller.id(),
                "The person who did the work cannot approve it", ENTITY_TYPE, id, "approve own job card");
        card.approve(caller.id(), caller.name());
        log.info("Job card approved id={} tenant={}", id, tenantId.getValue());
        return full(tenantId, card);
    }

    @Transactional
    public JobCardResponse sendBack(TenantId tenantId, Caller caller, UUID id, String reason) {
        AgJobCard card = visible(tenantId, caller, id);
        card.sendBack(reason);
        log.info("Job card sent back id={} tenant={}", id, tenantId.getValue());
        return full(tenantId, card);
    }

    // ── photos ───────────────────────────────────────────────────────────

    /** Checks the person may add a photo to this card (it is theirs, or they are a supervisor, and the card is not closed). */
    @Transactional(readOnly = true)
    public void requireMayAddPhoto(TenantId tenantId, Caller caller, UUID id) {
        AgJobCard card = forWork(tenantId, caller, id);
        AgJobCardRules.require(card.getStatus(), Action.ADD_PHOTO);
    }

    /** Checks the person may see this card's photos. */
    @Transactional(readOnly = true)
    public void requireMayViewPhotos(TenantId tenantId, Caller caller, UUID id) {
        visible(tenantId, caller, id);
    }

    /** The card a stored photo belongs to; a photo that is not a job card's answers "not found". */
    @Transactional(readOnly = true)
    public UUID cardOfEvidence(TenantId tenantId, UUID evidenceId) {
        List<UUID> found = jdbc.query("SELECT related_entity_id FROM evidence WHERE tenant_id = ? AND id = ? AND source_module = 'agriculture' "
                        + "AND related_entity_type = '" + ENTITY_TYPE + "'",
                (rs, n) -> (UUID) rs.getObject(1), tenantId.getValue(), evidenceId);
        if (found.isEmpty()) throw new ResourceNotFoundException("Evidence", evidenceId.toString());
        return found.get(0);
    }

    // ── helpers ──────────────────────────────────────────────────────────

    private static UUID orNone(UUID id) { return id == null ? NO_ID : id; }

    private AgJobCard visible(TenantId tenantId, Caller caller, UUID id) {
        AgJobCard card = cards.findByTenantAndId(tenantId, id).orElseThrow(() -> new ResourceNotFoundException("JobCard", id.toString()));
        if (!AgJobCardRules.mayView(caller.manager(), caller.id(), card.getAssignedTo())) throw new ResourceNotFoundException("JobCard", id.toString());
        return card;
    }

    private AgJobCard forWork(TenantId tenantId, Caller caller, UUID id) {
        AgJobCard card = visible(tenantId, caller, id);
        if (!AgJobCardRules.mayWork(caller.manager(), caller.id(), card.getAssignedTo())) throw new ResourceNotFoundException("JobCard", id.toString());
        return card;
    }

    private record Person(UUID id, String name) {}

    /** An active person of this company who is allowed to use this farm. */
    private Person person(TenantId tenantId, UUID userId, UUID farmId) {
        List<String> names = jdbc.query("SELECT first_name, last_name FROM users WHERE tenant_id = ? AND id = ? AND status = 'ACTIVE'",
                (rs, n) -> (rs.getString(1) + " " + rs.getString(2)).strip(), tenantId.getValue(), userId);
        if (names.isEmpty()) throw new ResourceNotFoundException("User", userId.toString());
        if (!AgFarmAccessRules.canUse(farmAccess.scopeOf(userId), farmId))
            throw new IllegalArgumentException("That person's access does not include this farm");
        return new Person(userId, names.get(0));
    }

    /** The area, group and crop cycle a card points at must exist in this company and sit on the card's farm. */
    private void checkLinks(TenantId tenantId, UUID farmId, UUID areaId, UUID groupId, UUID cropCycleId) {
        references.checkPlacement(tenantId, farmId, areaId, null);
        if (groupId != null) {
            AgGroup g = groups.findActiveById(tenantId, groupId).orElseThrow(() -> new ResourceNotFoundException("Group", groupId.toString()));
            AgReferenceRules.requireOnFarm("group " + g.getBatchNumber(), g.getFarmId(), farmId);
        }
        if (cropCycleId != null) {
            AgCropCycle c = cropCycles.findActiveById(tenantId, cropCycleId).orElseThrow(() -> new ResourceNotFoundException("CropCycle", cropCycleId.toString()));
            AgReferenceRules.requireOnFarm("crop cycle", c.getFarmId(), farmId);
        }
    }

    private record Counts(int total, int done, BigDecimal hours) {}

    private Map<UUID, Counts> counts(TenantId tenantId, List<AgJobCard> list) {
        List<UUID> ids = list.stream().map(AgJobCard::getId).toList();
        if (ids.isEmpty()) return Map.of();
        Map<UUID, List<AgJobCardItem>> byCardItems = items.findForCards(tenantId, ids).stream().collect(Collectors.groupingBy(AgJobCardItem::getJobCardId));
        Map<UUID, List<AgJobCardTime>> byCardTime = times.findForCards(tenantId, ids).stream().collect(Collectors.groupingBy(AgJobCardTime::getJobCardId));
        Map<UUID, Counts> out = new java.util.HashMap<>();
        for (UUID id : ids) {
            List<AgJobCardItem> its = byCardItems.getOrDefault(id, List.of());
            BigDecimal hours = byCardTime.getOrDefault(id, List.of()).stream().map(AgJobCardTime::getHours).reduce(BigDecimal.ZERO, BigDecimal::add);
            out.put(id, new Counts(its.size(), (int) its.stream().filter(AgJobCardItem::isDone).count(), hours));
        }
        return out;
    }

    private JobCardResponse full(TenantId tenantId, AgJobCard card) {
        List<AgJobCardItem> its = items.findForCard(tenantId, card.getId());
        List<AgJobCardTime> ts = times.findForCard(tenantId, card.getId());
        List<JobCardResponse.Item> itemRows = new ArrayList<>();
        for (AgJobCardItem i : its) itemRows.add(new JobCardResponse.Item(i.getId(), i.getPosition(), i.getText(), i.isDone(), i.getDoneAt(), i.getDoneByName()));
        List<JobCardResponse.Time> timeRows = new ArrayList<>();
        for (AgJobCardTime t : ts) timeRows.add(new JobCardResponse.Time(t.getId(), t.getWorkerId(), t.getWorkerName(), t.getWorkDate(), t.getHours(), t.getNote()));
        BigDecimal hours = ts.stream().map(AgJobCardTime::getHours).reduce(BigDecimal.ZERO, BigDecimal::add);
        return toResponse(card, itemRows, timeRows, new Counts(its.size(), (int) its.stream().filter(AgJobCardItem::isDone).count(), hours));
    }

    private JobCardResponse toResponse(AgJobCard c, List<JobCardResponse.Item> itemRows, List<JobCardResponse.Time> timeRows, Counts n) {
        boolean open = AgJobCardRules.OPEN.equals(c.getStatus()) || AgJobCardRules.ASSIGNED.equals(c.getStatus()) || AgJobCardRules.IN_PROGRESS.equals(c.getStatus());
        boolean overdue = open && c.getDueDate() != null && c.getDueDate().isBefore(LocalDate.now(BUSINESS_ZONE));
        return new JobCardResponse(c.getId(), c.getFarmId(), c.getTitle(), c.getInstructions(), c.getTaskType(), c.getPriority(), c.getStatus(),
                c.getDueDate(), overdue, c.getProductionAreaId(), c.getGroupId(), c.getCropCycleId(),
                c.getAssignedTo(), c.getAssignedToName(), c.getAssignedAt(), c.getStartedAt(), c.getSubmittedAt(), c.getCompletionNote(),
                c.getApprovedAt(), c.getApprovedByName(), c.getReturnedAt(), c.getReturnReason(), c.getCancelledAt(), c.getCancelReason(),
                n == null ? 0 : n.total(), n == null ? 0 : n.done(), n == null ? BigDecimal.ZERO : n.hours(),
                itemRows, timeRows, c.getAudit() == null ? null : c.getAudit().getCreatedByName(), c.getCreatedAt(), c.getUpdatedAt());
    }
}
