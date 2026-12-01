package za.co.handyflow.platform.crm.application.internal;

import jakarta.persistence.criteria.Predicate;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.springframework.data.jpa.domain.Specification;
import za.co.handyflow.platform.crm.domain.model.Customer;
import za.co.handyflow.platform.shared.TenantId;

/**
 * Lets the database throw away customers that cannot be in a segment before they are read into memory.
 *
 * It only ever narrows: every customer the full rules ({@link SegmentRules#matches}) would accept is still read, and the full rules are
 * then applied to what is read. So the result of a segment is decided by the rules, not by this class; this class only decides how
 * much has to be read. A condition is passed to the database only when the database's answer is the same as, or wider than, the rules'
 * answer. Tags, deal value and custom fields are not pushed down, and neither is "has no email/phone" (blank means different things to
 * Java and to SQL, and the wider answer would be wrong for it).
 */
final class SegmentPrefilter {
    private SegmentPrefilter() {}

    /** The customers of this tenant that are not deleted and pass what the database can answer. */
    static Specification<Customer> of(TenantId tenantId, List<SegmentPlan.Part> parts) {
        return (root, q, cb) -> {
            List<Predicate> ps = new ArrayList<>();
            ps.add(cb.equal(root.get("tenantId"), tenantId));
            ps.add(cb.isNull(root.get("deletedAt")));
            for (SegmentPlan.Part p : parts) {
                var path = root.<Object>get(p.attribute());
                switch (p.kind()) {
                    case "EQ" -> ps.add(cb.equal(path, p.value()));
                    case "NE" -> ps.add(cb.or(cb.isNull(path), cb.notEqual(path, p.value())));
                    case "NULL" -> ps.add(cb.isNull(path));
                    case "NOT_NULL" -> ps.add(cb.isNotNull(path));
                    case "SINCE" -> ps.add(cb.greaterThanOrEqualTo(root.<Instant>get(p.attribute()), (Instant) p.value()));
                    case "BEFORE" -> ps.add(cb.lessThan(root.<Instant>get(p.attribute()), (Instant) p.value()));
                    case "FILLED" -> {
                        var s = root.<String>get(p.attribute());
                        ps.add(cb.isNotNull(s));
                        ps.add(cb.notEqual(cb.trim(s), ""));
                    }
                    default -> { }
                }
            }
            return cb.and(ps.toArray(new Predicate[0]));
        };
    }
}
