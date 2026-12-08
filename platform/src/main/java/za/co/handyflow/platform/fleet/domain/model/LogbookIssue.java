package za.co.handyflow.platform.fleet.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** A SARS logbook as it was issued: the PDF is stored once and never rewritten, so later trip edits cannot change what was handed over. */
@Entity
@Table(name = "fleet_logbook_issues")
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class LogbookIssue {
    @Id
    private UUID id = UUID.randomUUID();

    @Embedded
    @AttributeOverride(name = "value", column = @Column(name = "tenant_id", nullable = false))
    private TenantId tenantId;

    @Column(name = "vehicle_id", nullable = false)
    private UUID vehicleId;

    @Column(name = "driver_id")
    private UUID driverId;

    @Column(name = "period_from", nullable = false)
    private LocalDate periodFrom;

    @Column(name = "period_to", nullable = false)
    private LocalDate periodTo;

    @Column(name = "document_number", nullable = false, length = 60)
    private String documentNumber;

    @Column(name = "storage_key", nullable = false, length = 500)
    private String storageKey;

    @Column(name = "file_name", nullable = false, length = 200)
    private String fileName;

    @Column(name = "size_bytes", nullable = false)
    private long sizeBytes;

    @Column(nullable = false, length = 64)
    private String sha256;

    @Column(name = "opening_odometer")
    private Integer openingOdometer;

    @Column(name = "closing_odometer")
    private Integer closingOdometer;

    @Column(name = "total_km", nullable = false)
    private int totalKm;

    @Column(name = "business_km", nullable = false)
    private int businessKm;

    @Column(name = "private_km", nullable = false)
    private int privateKm;

    @Column(name = "trip_count", nullable = false)
    private int tripCount;

    @Column(name = "issued_by")
    private UUID issuedBy;

    @Column(name = "issued_at", nullable = false)
    private Instant issuedAt;

    public static LogbookIssue issue(TenantId tenantId, UUID vehicleId, UUID driverId, LocalDate from, LocalDate to,
                                     String documentNumber, String storageKey, String fileName, long sizeBytes, String sha256,
                                     Integer opening, Integer closing, int totalKm, int businessKm, int privateKm, int tripCount, UUID by) {
        LogbookIssue i = new LogbookIssue();
        i.tenantId = tenantId;
        i.vehicleId = vehicleId;
        i.driverId = driverId;
        i.periodFrom = from;
        i.periodTo = to;
        i.documentNumber = documentNumber;
        i.storageKey = storageKey;
        i.fileName = fileName;
        i.sizeBytes = sizeBytes;
        i.sha256 = sha256;
        i.openingOdometer = opening;
        i.closingOdometer = closing;
        i.totalKm = totalKm;
        i.businessKm = businessKm;
        i.privateKm = privateKm;
        i.tripCount = tripCount;
        i.issuedBy = by;
        i.issuedAt = Instant.now();
        return i;
    }
}
