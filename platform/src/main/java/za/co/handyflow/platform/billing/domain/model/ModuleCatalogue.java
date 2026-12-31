package za.co.handyflow.platform.billing.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "module_catalogue")
@Getter
@NoArgsConstructor
public class ModuleCatalogue {

    @Id UUID id;
    @Column(name = "key", unique = true) String key;
    String name;
    String description;
    @Column(name = "monthly_price") BigDecimal monthlyPrice;
    String currency = "ZAR";
    String icon;
    String category;
    boolean active = true;
    /** The switch HandyFlow staff use. {@code active} is the older column; a module is offered when both say so. */
    @Column(name = "is_active") boolean offered = true;
    /** SOLD, CORE or SERVICE; see V1526. Only a SOLD module can be added or removed. */
    String kind = "SOLD";
    /** For menus and tiles. */
    @Column(name = "short_name") String shortName;
    /** One line of use. */
    String summary;
    /** A colour family of the theme. */
    String colour = "NEUTRAL";
    String audience = "BUSINESS";
    @Column(name = "at_signup") boolean atSignup;
    /** Lowest HandyFlow tier that may add it, or null. */
    @Column(name = "min_platform_tier") String minPlatformTier;
    /** Why it is free on purpose, or null (V1545). */
    @Column(name = "free_reason") String freeReason;
    @Column(name = "sort_order") int sortOrder;
    @Column(name = "created_at") Instant createdAt;

    public boolean isSold() { return "SOLD".equals(kind); }

    /** May be added now. A company that has it keeps it either way. */
    public boolean isOnSale() { return active && offered; }

    /** Free because that was decided, not because the price is missing. */
    public boolean isFreeOnPurpose() { return isSold() && freeReason != null && (monthlyPrice == null || monthlyPrice.signum() <= 0); }

    /** The menu name, or the full name when none was given. */
    public String menuName() { return shortName == null || shortName.isBlank() ? name : shortName; }
}