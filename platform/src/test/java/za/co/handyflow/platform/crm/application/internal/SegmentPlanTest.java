package za.co.handyflow.platform.crm.application.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.crm.application.internal.SegmentPlan.Part;
import za.co.handyflow.platform.crm.application.internal.SegmentRules.Condition;
import za.co.handyflow.platform.crm.application.internal.SegmentRules.Subject;
import za.co.handyflow.platform.crm.domain.model.CustomerStatus;
import za.co.handyflow.platform.crm.domain.model.CustomerType;
import za.co.handyflow.platform.crm.domain.model.LeadSource;
import za.co.handyflow.platform.crm.domain.model.LeadStage;

class SegmentPlanTest {
    static final Instant NOW = Instant.parse("2026-11-30T12:00:00Z");
    static final UUID OWNER = UUID.fromString("11111111-1111-4111-8111-111111111111");

    /** What the database would answer for a part, written out the way SQL treats nulls. */
    static boolean sql(Part p, Subject s) {
        Object have = switch (p.attribute()) {
            case "customerType" -> s.type(); case "status" -> s.status(); case "leadSource" -> s.source(); case "pipelineStage" -> s.stage();
            case "ownerId" -> s.ownerId(); case "createdAt" -> s.createdAt(); case "updatedAt" -> s.updatedAt();
            case "email" -> s.hasEmail() ? "a@b" : null; case "phone" -> s.hasPhone() ? "082" : null;
            default -> throw new IllegalStateException(p.attribute());
        };
        return switch (p.kind()) {
            case "EQ" -> have != null && have.equals(p.value());
            case "NE" -> have == null || !have.equals(p.value());
            case "NULL" -> have == null;
            case "NOT_NULL" -> have != null;
            case "SINCE" -> have != null && !((Instant) have).isBefore((Instant) p.value());
            case "BEFORE" -> have != null && ((Instant) have).isBefore((Instant) p.value());
            case "FILLED" -> have != null;
            default -> throw new IllegalStateException(p.kind());
        };
    }

    static List<Subject> people() {
        List<Subject> out = new ArrayList<>();
        for (CustomerType t : CustomerType.values()) for (CustomerStatus st : new CustomerStatus[]{CustomerStatus.ACTIVE, CustomerStatus.values()[CustomerStatus.values().length - 1]})
            for (LeadSource src : new LeadSource[]{null, LeadSource.values()[0], LeadSource.values()[LeadSource.values().length - 1]})
                for (LeadStage stage : new LeadStage[]{null, LeadStage.values()[0], LeadStage.values()[LeadStage.values().length - 1]})
                    for (UUID owner : new UUID[]{null, OWNER, UUID.randomUUID()})
                        for (Instant when : new Instant[]{null, NOW.minus(Duration.ofDays(3)), NOW.minus(Duration.ofDays(40)), NOW.minus(Duration.ofDays(400))})
                            for (boolean has : new boolean[]{true, false})
                                out.add(new Subject(t, st, src, stage, owner, Set.of(), BigDecimal.TEN, when, when, has, has));
        return out;
    }

    static List<List<Condition>> segments() {
        CustomerType t = CustomerType.values()[0];
        List<Condition> each = List.of(
                new Condition("TYPE", "IS", t.name()), new Condition("TYPE", "IS_NOT", t.name()),
                new Condition("STATUS", "IS", CustomerStatus.ACTIVE.name()), new Condition("STATUS", "IS_NOT", CustomerStatus.ACTIVE.name()),
                new Condition("SOURCE", "IS", LeadSource.values()[0].name()), new Condition("SOURCE", "IS_NOT", LeadSource.values()[0].name()),
                new Condition("STAGE", "IS", LeadStage.values()[0].name()), new Condition("STAGE", "IS_NOT", LeadStage.values()[0].name()),
                new Condition("OWNER", "IS", OWNER.toString()), new Condition("OWNER", "IS_NOT", OWNER.toString()),
                new Condition("OWNER", "IS", "UNASSIGNED"), new Condition("OWNER", "IS_NOT", "UNASSIGNED"),
                new Condition("CREATED", "WITHIN_DAYS", "30"), new Condition("CREATED", "OLDER_THAN_DAYS", "30"),
                new Condition("UPDATED", "WITHIN_DAYS", "7"), new Condition("UPDATED", "OLDER_THAN_DAYS", "365"),
                new Condition("EMAIL", "IS_SET", ""), new Condition("EMAIL", "IS_NOT_SET", ""),
                new Condition("PHONE", "IS_SET", ""), new Condition("PHONE", "IS_NOT_SET", ""),
                new Condition("TAG", "HAS", "vip"), new Condition("DEAL_VALUE", "GREATER_THAN", "5"));
        List<List<Condition>> out = new ArrayList<>();
        for (Condition c : each) out.add(List.of(c));
        for (int i = 0; i < each.size(); i++) for (int j = i + 1; j < each.size(); j += 3) out.add(List.of(each.get(i), each.get(j)));
        return out;
    }

    @Test void theDatabaseNeverDropsSomeoneTheRulesWouldKeep() {
        int checked = 0, kept = 0;
        for (List<Condition> conditions : segments()) {
            List<Part> parts = SegmentPlan.plan(conditions, NOW);
            for (Subject s : people()) {
                if (!SegmentRules.matches(conditions, s, NOW)) continue;
                kept++;
                for (Part p : parts) assertThat(sql(p, s)).as(conditions + " / " + p + " / " + s).isTrue();
                checked++;
            }
        }
        assertThat(kept > 1000).isTrue();
        assertThat(checked).isEqualTo(kept);
    }

    @Test void exactConditionsGiveTheSameAnswerNotJustAWiderOne() {
        // everything except "has email/phone" is pushed down exactly
        for (List<Condition> conditions : segments()) {
            if (conditions.stream().anyMatch(c -> "EMAIL".equals(c.field()) || "PHONE".equals(c.field()))) continue;
            List<Part> parts = SegmentPlan.plan(conditions, NOW);
            for (Subject s : people()) {
                boolean viaDb = parts.stream().allMatch(p -> sql(p, s));
                boolean rules = conditions.stream().allMatch(c -> !List.of("TAG", "DEAL_VALUE").contains(c.field()) ? SegmentRules.matches(List.of(c), s, NOW) : true);
                assertThat(viaDb).as(conditions + " / " + s).isEqualTo(rules);
            }
        }
    }

    @Test void whatCannotBeAnsweredIsLeftOut() {
        assertThat(SegmentPlan.plan(List.of(new Condition("TAG", "HAS", "vip"), new Condition("DEAL_VALUE", "GREATER_THAN", "5"),
                new Condition("EMAIL", "IS_NOT_SET", ""), new Condition("PHONE", "IS_NOT_SET", ""), new Condition("CF:fleet", "IS", "x")), NOW)).isEmpty();
    }

    @Test void aValueThatNoLongerReadsIsLeftOutRatherThanFailing() {
        assertThat(SegmentPlan.plan(List.of(new Condition("TYPE", "IS", "NO_SUCH_TYPE"), new Condition("OWNER", "IS", "not-a-uuid"),
                new Condition("CREATED", "WITHIN_DAYS", "abc")), NOW)).isEmpty();
    }

    @Test void theServiceUsesItAndShareOneFullReadWhenNothingNarrows() throws Exception {
        String s = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/crm/application/internal/SegmentService.java"));
        assertThat(s.contains("SegmentPlan.plan(conditions, now)")).isTrue();
        assertThat(s.contains("SegmentPrefilter.of(tenantId, parts)")).isTrue();
        assertThat(s.contains("if (parts.isEmpty()) return everyone.get();")).isTrue();
        assertThat(s.contains("customers.findAllActiveForExport(tenantId)).stream().filter")).isFalse(); // the full read is no longer the only way in
        assertThat(s.contains("SegmentRules.matches(conditions, subject(c), now, types)")).isTrue();      // the rules still decide
        assertThat(Files.readString(Path.of("src/main/java/za/co/handyflow/platform/crm/domain/repository/CustomerRepository.java")).contains("JpaSpecificationExecutor<Customer>")).isTrue();
    }
}
