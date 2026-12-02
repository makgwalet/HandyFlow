package za.co.handyflow.platform.recruitmentagency.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

/** A named set of candidate filters that anyone in the agency can apply. Saving under an existing name replaces it. */
@Entity
@Table(name = "reca_saved_searches")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RecAgencySavedSearch {

    public static final int MAX_PER_AGENCY = 50;

    @Id
    private UUID id = UUID.randomUUID();

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "name", nullable = false)
    private String name;

    @Column(name = "city")
    private String city;

    @Column(name = "province")
    private String province;

    @Column(name = "notice_period")
    private String noticePeriod;

    @Column(name = "work_auth")
    private String workAuth;

    @Column(name = "min_years")
    private Integer minYears;

    @Column(name = "has_cv", nullable = false)
    private boolean hasCv;

    @Column(name = "skills")
    private String skills;

    @Column(name = "created_by")
    private UUID createdBy;

    @Column(name = "created_by_name")
    private String createdByName;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public static RecAgencySavedSearch create(UUID tenantId, String name, UUID createdBy, String createdByName) {
        RecAgencySavedSearch s = new RecAgencySavedSearch();
        s.tenantId = tenantId;
        s.name = checkName(name);
        s.createdBy = createdBy;
        s.createdByName = createdByName;
        s.createdAt = Instant.now();
        s.updatedAt = s.createdAt;
        return s;
    }

    public static String checkName(String name) {
        String n = name == null ? "" : name.trim().replaceAll("\\s+", " ");
        if (n.isEmpty()) throw new IllegalArgumentException("Give the search a name");
        if (n.length() > 60) throw new IllegalArgumentException("Keep the name under 60 characters");
        return n;
    }

    /** Takes the filters as the pool screen cleaned them: blank text and 0 mean no filter. */
    public void setFilters(String city, String province, String notice, String workAuth, int minYears, boolean hasCv, String skills,
                           UUID updatedBy, String updatedByName) {
        this.city = blankToNull(city);
        this.province = blankToNull(province);
        this.noticePeriod = blankToNull(notice);
        this.workAuth = blankToNull(workAuth);
        this.minYears = minYears > 0 ? minYears : null;
        this.hasCv = hasCv;
        this.skills = blankToNull(skills);
        this.createdBy = updatedBy;
        this.createdByName = updatedByName;
        this.updatedAt = Instant.now();
    }

    /** True when nothing is filtered, which is not worth saving. */
    public boolean isEmpty() {
        return city == null && province == null && noticePeriod == null && workAuth == null && minYears == null && !hasCv && skills == null;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
