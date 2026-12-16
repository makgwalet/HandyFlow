package za.co.handyflow.platform.pos.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.UUID;

/** A named counter. A till with sessions is retired (inactive), never deleted. */
@Entity
@Table(name = "pos_tills")
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class PosTill {

    @Id private UUID id = UUID.randomUUID();

    @Embedded
    @AttributeOverride(name = "value", column = @Column(name = "tenant_id", nullable = false))
    private TenantId tenantId;

    @Column(nullable = false, length = 20)  private String code;
    @Column(nullable = false, length = 100) private String name;
    @Column(nullable = false)               private boolean active = true;

    @Version private Long version;

    @Column(name = "created_at", nullable = false) private Instant createdAt;
    @Column(name = "updated_at", nullable = false) private Instant updatedAt;

    public static PosTill create(TenantId tenantId, String code, String name) {
        PosTill t = new PosTill();
        t.tenantId  = tenantId;
        t.code      = code;
        t.name      = name;
        t.createdAt = Instant.now();
        t.updatedAt = Instant.now();
        return t;
    }

    public void rename(String name)    { this.name = name;     this.updatedAt = Instant.now(); }
    public void setActive(boolean on)  { this.active = on;     this.updatedAt = Instant.now(); }
}
