package za.co.handyflow.platform.bookkeeping.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.UUID;

/** One accepted statement file for a client's bank account. The file's SHA-256 stops the same file being imported twice. */
@Entity
@Table(name = "bk_statement_imports")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class BkStatementImport {

    @Id
    private UUID id = UUID.randomUUID();

    @Embedded
    @AttributeOverride(name = "value", column = @Column(name = "tenant_id", nullable = false))
    private TenantId tenantId;

    @Column(name = "client_id", nullable = false)
    private UUID clientId;

    @Column(name = "bank_account_id", nullable = false)
    private UUID bankAccountId;

    @Column(name = "file_sha256", nullable = false, length = 64)
    private String fileSha256;

    @Column(name = "row_count", nullable = false)
    private int rowCount;

    @Column(name = "imported_count", nullable = false)
    private int importedCount;

    @Column(name = "skipped_count", nullable = false)
    private int skippedCount;

    @Column(name = "imported_by")
    private UUID importedBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public static BkStatementImport create(TenantId tenantId, UUID clientId, UUID bankAccountId, String fileSha256,
                                           int rowCount, UUID importedBy) {
        BkStatementImport i = new BkStatementImport();
        i.tenantId = tenantId;
        i.clientId = clientId;
        i.bankAccountId = bankAccountId;
        i.fileSha256 = fileSha256;
        i.rowCount = rowCount;
        i.importedBy = importedBy;
        i.createdAt = Instant.now();
        return i;
    }

    public void setCounts(int imported, int skipped) { this.importedCount = imported; this.skippedCount = skipped; }
}
