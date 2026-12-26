package za.co.handyflow.platform.identity.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.UUID;

@Entity
@Table(name = "permissions")
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class Permission {
    @Id
    private UUID id = UUID.randomUUID();

    // WHY no tenantId on Permission?
    // Permissions are SYSTEM-LEVEL — defined by us, not per-tenant.
    // Examples: USER_READ, INVOICE_CREATE, REPORT_VIEW
    // Every tenant gets the same set of permissions.
    // What differs per-tenant is which ROLES have which permissions.
    @Column(nullable = false, unique = true)
    private String name;

    private String description;

    /**
     * Whether this permission only grants read access — see migration
     * V287 for the full rationale (backs admin impersonation's read-only
     * authority set). Defaults false; only permissions explicitly marked
     * true are ever granted to an impersonation session.
     */
    @Column(name = "is_read_only", nullable = false)
    private boolean readOnly = false;

    /** In the ADMINISTRATOR role of a new company (V1530). False for a new permission until somebody decides. */
    @Column(name = "administrator_holds", nullable = false)
    private boolean administratorHolds = false;

    public static Permission of(String name, String description) {
        Permission p = new Permission();
        p.name = name.toUpperCase().trim();
        p.description = description;
        return p;
    }
}
