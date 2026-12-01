package za.co.handyflow.platform.crm.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.crm.application.internal.SegmentRules.Condition;
import za.co.handyflow.platform.crm.application.internal.SegmentRules.Subject;
import za.co.handyflow.platform.crm.domain.model.CustomField;
import za.co.handyflow.platform.crm.domain.model.CustomFieldType;
import za.co.handyflow.platform.crm.domain.model.Customer;
import za.co.handyflow.platform.crm.domain.model.Segment;
import za.co.handyflow.platform.crm.domain.repository.CustomFieldRepository;
import za.co.handyflow.platform.crm.domain.repository.CustomerRepository;
import za.co.handyflow.platform.crm.domain.repository.SegmentRepository;
import za.co.handyflow.platform.crm.dto.SegmentConditionDto;
import za.co.handyflow.platform.crm.dto.SegmentMembersResponse;
import za.co.handyflow.platform.crm.dto.SegmentRequest;
import za.co.handyflow.platform.crm.dto.SegmentResponse;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Saved segments and who is in them. Membership is worked out from the live customer list each time. */
@Slf4j
@Service
@RequiredArgsConstructor
public class SegmentService {

    static final int MEMBER_LIMIT = 200;

    private final SegmentRepository repository;
    private final CustomerRepository customers;
    private final CustomFieldRepository customFields;

    @Transactional(readOnly = true)
    public List<SegmentResponse> list(TenantId tenantId) {
        var segments = repository.findAllForTenant(tenantId);
        if (segments.isEmpty()) return List.of();   // nothing to count: do not read every customer
        Instant now = Instant.now();
        var types = typesOf(tenantId);
        var all = new java.util.ArrayList<List<Customer>>(1);   // read at most once, and only if a segment cannot be narrowed
        java.util.function.Supplier<List<Customer>> everyone = () -> { if (all.isEmpty()) all.add(customers.findAllActiveForExport(tenantId)); return all.get(0); };
        return segments.stream()
                .map(s -> { var c = conditionsOf(s); return toResponse(s, count(c, candidates(tenantId, c, now, everyone), now, types)); }).toList();
    }

    @Transactional
    public SegmentResponse create(TenantId tenantId, UUID userId, SegmentRequest req) {
        var conditions = checked(tenantId, req);
        if (repository.findAllForTenant(tenantId).size() >= SegmentRules.MAX_SEGMENTS) {
            throw new IllegalArgumentException("An account can have at most " + SegmentRules.MAX_SEGMENTS + " segments.");
        }
        var segment = repository.save(Segment.create(tenantId, req.name(), toStored(conditions), userId));
        log.info("[CRM] Segment created id={} tenant={}", segment.getId(), tenantId);
        return toResponse(segment, count(conditions, candidates(tenantId, conditions, Instant.now()), Instant.now(), typesOf(tenantId)));
    }

    @Transactional
    public SegmentResponse update(TenantId tenantId, UUID id, SegmentRequest req) {
        var segment = find(tenantId, id);
        var conditions = checked(tenantId, req);
        segment.update(req.name(), toStored(conditions));
        repository.save(segment);
        return toResponse(segment, count(conditions, candidates(tenantId, conditions, Instant.now()), Instant.now(), typesOf(tenantId)));
    }

    @Transactional
    public void delete(TenantId tenantId, UUID id) {
        repository.delete(find(tenantId, id));
    }

    /** How many customers a set of conditions would match, with a sample, without saving anything. */
    @Transactional(readOnly = true)
    public SegmentMembersResponse preview(TenantId tenantId, SegmentRequest req) {
        List<Condition> conditions = SegmentRules.clean(fromDtos(req.conditions()));
        var fields = customFields.findActiveForTenant(tenantId);
        String problem = SegmentRules.problem(conditions, typesOf(fields), optionsOf(fields));
        if (problem != null) throw new IllegalArgumentException(problem);
        Instant now = Instant.now();
        return members(conditions, candidates(tenantId, conditions, now), now, typesOf(fields));
    }

    @Transactional(readOnly = true)
    public SegmentMembersResponse members(TenantId tenantId, UUID id) {
        var conditions = conditionsOf(find(tenantId, id));
        Instant now = Instant.now();
        return members(conditions, candidates(tenantId, conditions, now), now, typesOf(tenantId));
    }

    /** Every customer a segment matches, not just the sample that {@link #members} shows. */
    @Transactional(readOnly = true)
    public List<UUID> memberIds(TenantId tenantId, UUID id) {
        List<Condition> conditions = conditionsOf(find(tenantId, id));
        Instant now = Instant.now();
        var types = typesOf(tenantId);
        return candidates(tenantId, conditions, now).stream().filter(c -> SegmentRules.matches(conditions, subject(c), now, types)).map(Customer::getId).toList();
    }

    /** The customers worth checking against the rules: what the database cannot rule out, in name order (same order as the full list). */
    private List<Customer> candidates(TenantId tenantId, List<Condition> conditions, Instant now) {
        return candidates(tenantId, conditions, now, () -> customers.findAllActiveForExport(tenantId));
    }

    private List<Customer> candidates(TenantId tenantId, List<Condition> conditions, Instant now, java.util.function.Supplier<List<Customer>> everyone) {
        var parts = SegmentPlan.plan(conditions, now);
        if (parts.isEmpty()) return everyone.get();   // nothing the database can answer: the full list, as before
        return customers.findAll(SegmentPrefilter.of(tenantId, parts), org.springframework.data.domain.Sort.by("name").ascending());
    }

    private Segment find(TenantId tenantId, UUID id) {
        return repository.findByIdAndTenant(tenantId, id).orElseThrow(() -> new ResourceNotFoundException("Segment", id.toString()));
    }

    private Map<String, CustomFieldType> typesOf(TenantId tenantId) { return typesOf(customFields.findActiveForTenant(tenantId)); }

    private static Map<String, CustomFieldType> typesOf(List<CustomField> fields) {
        Map<String, CustomFieldType> out = new HashMap<>();
        fields.forEach(f -> out.put(f.getKey(), f.getType()));
        return out;
    }

    private static Map<String, List<String>> optionsOf(List<CustomField> fields) {
        Map<String, List<String>> out = new HashMap<>();
        fields.forEach(f -> out.put(f.getKey(), f.getOptions() == null ? List.of() : f.getOptions()));
        return out;
    }

    private List<Condition> checked(TenantId tenantId, SegmentRequest req) {
        String name = req.name() == null ? "" : req.name().strip();
        if (name.isEmpty() || name.length() > SegmentRules.MAX_NAME) {
            throw new IllegalArgumentException("A segment name must be 1 to " + SegmentRules.MAX_NAME + " characters.");
        }
        List<Condition> conditions = SegmentRules.clean(fromDtos(req.conditions()));
        var fields = customFields.findActiveForTenant(tenantId);
        String problem = SegmentRules.problem(conditions, typesOf(fields), optionsOf(fields));
        if (problem != null) throw new IllegalArgumentException(problem);
        return conditions;
    }

    private static List<Condition> fromDtos(List<SegmentConditionDto> dtos) {
        return dtos == null ? List.of() : dtos.stream().map(d -> d == null ? null : new Condition(d.field(), d.op(), d.value())).toList();
    }

    private static List<Map<String, String>> toStored(List<Condition> conditions) {
        return conditions.stream().map(c -> {
            Map<String, String> m = new HashMap<>();
            m.put("field", c.field());
            m.put("op", c.op());
            m.put("value", c.value());
            return m;
        }).toList();
    }

    private static List<Condition> conditionsOf(Segment s) {
        return s.getConditions().stream().map(m -> new Condition(m.get("field"), m.get("op"), m.get("value"))).toList();
    }

    private static Subject subject(Customer c) {
        return new Subject(c.getCustomerType(), c.getStatus(), c.getLeadSource(), c.getPipelineStage(), c.getOwnerId(),
                c.getTags() == null ? java.util.Set.of() : new LinkedHashSet<>(c.getTags()), c.getDealValue(), c.getCreatedAt(), c.getUpdatedAt(),
                c.getEmail() != null && !c.getEmail().isBlank(), c.getPhone() != null && !c.getPhone().isBlank(),
                c.getCustomValues() == null ? Map.of() : c.getCustomValues());
    }

    private static int count(List<Condition> conditions, List<Customer> everyone, Instant now, Map<String, CustomFieldType> types) {
        int n = 0;
        for (Customer c : everyone) if (SegmentRules.matches(conditions, subject(c), now, types)) n++;
        return n;
    }

    private static SegmentMembersResponse members(List<Condition> conditions, List<Customer> everyone, Instant now, Map<String, CustomFieldType> types) {
        var rows = new java.util.ArrayList<SegmentMembersResponse.Member>();
        int total = 0;
        for (Customer c : everyone) {
            if (!SegmentRules.matches(conditions, subject(c), now, types)) continue;
            total++;
            if (rows.size() < MEMBER_LIMIT) rows.add(new SegmentMembersResponse.Member(c.getId(), c.getName(), c.getEmail(), c.getPhone(),
                    c.getCustomerType() == null ? null : c.getCustomerType().name(), c.getStatus() == null ? null : c.getStatus().name()));
        }
        return new SegmentMembersResponse(total, total > rows.size(), rows);
    }

    private static SegmentResponse toResponse(Segment s, int count) {
        return new SegmentResponse(s.getId(), s.getName(),
                conditionsOf(s).stream().map(c -> new SegmentConditionDto(c.field(), c.op(), c.value())).toList(), count);
    }
}
