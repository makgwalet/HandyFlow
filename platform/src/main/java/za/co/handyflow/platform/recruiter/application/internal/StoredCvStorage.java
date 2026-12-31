package za.co.handyflow.platform.recruiter.application.internal;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import za.co.handyflow.platform.documents.application.DocumentScanner;
import za.co.handyflow.platform.documents.application.DocumentStore;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.io.IOException;

/**
 * CVs in the shared document store: the same file on every server and in every backup of the database, with a hash check on each read, the
 * nightly check, and encryption when app.documents.store.encrypt is on. The store leaves the malware scan to its callers, so it is done here
 * with the scanner and the rule (documents.scan.*) of the Document Service.
 * <p>
 * A reference says where its file is, so changing recruiter.cv-storage.provider ("store", or "local" for a developer's computer) only
 * changes where NEW files go. That also makes it safe to go back.
 */
@Slf4j
@Component
public class StoredCvStorage implements CvStorage {

    static final String PREFIX = "store://", MODULE = "RECRUITER";

    private final DocumentStore store;
    private final DocumentScanner scanner;
    private final LocalCvStorage disk;
    private final boolean toStore, scanRequired;

    public StoredCvStorage(DocumentStore store, DocumentScanner scanner, LocalCvStorage disk,
                           @Value("${recruiter.cv-storage.provider:store}") String provider,
                           @Value("${documents.scan.required:false}") boolean scanRequired,
                           @Value("${file-storage.provider:database}") String files) {
        this.store = store;
        this.scanner = scanner;
        this.disk = disk;
        this.scanRequired = scanRequired;
        this.toStore = switch (provider == null ? "" : provider.trim()) {
            case "", "store" -> true;
            case "local" -> false;
            default -> throw new IllegalStateException("recruiter.cv-storage.provider must be store or local, not " + provider);
        };
        if (!toStore || "local".equals(files)) log.warn("New CVs are written to the disk of this server only. Use this on a developer's computer, never for customers");
    }

    boolean toStore() { return toStore; }

    @Override
    public String store(TenantId tenantId, byte[] bytes) {
        scan(bytes);
        try {
            // Always the same name: the key outlives the file in the store's register, so it must not hold the name of a person.
            return toStore ? PREFIX + store.put(tenantId, MODULE, "recruiter/cv/" + tenantId.getValue(), "cv.pdf", "application/pdf", bytes) : disk.write(bytes);
        } catch (IOException e) {
            log.error("A CV could not be stored: {}", e.getMessage(), e);
            throw new HandyFlowException("Failed to store CV", HttpStatus.INTERNAL_SERVER_ERROR, "CV_STORE_FAILED");
        }
    }

    @Override
    public byte[] retrieve(TenantId tenantId, String reference) {
        if (!LocalCvStorage.owns(reference) && !owns(reference)) throw new IllegalArgumentException("Not a stored CV");
        try {
            byte[] bytes = owns(reference) ? store.get(tenantId, key(reference)) : disk.read(reference);
            if (bytes != null) return bytes;
            log.error("CV file missing: {} is not in {} on this server", reference, disk.folder());
        } catch (IOException | RuntimeException e) {
            log.error("CV could not be read, reference={}: {}", reference, e.getMessage());
        }
        throw new HandyFlowException("This CV is missing or damaged in storage. Ask the applicant to upload it again",
                HttpStatus.INTERNAL_SERVER_ERROR, "CV_READ_FAILED");
    }

    @Override
    public void delete(TenantId tenantId, String reference, String reason) {
        try {
            if (owns(reference)) store.delete(tenantId, key(reference), reason);
            else if (LocalCvStorage.owns(reference)) disk.delete(reference);
        } catch (IOException e) {
            log.error("CV could not be deleted, reference={}: {}", reference, e.getMessage());
            throw new HandyFlowException("Stored CV could not be deleted", HttpStatus.INTERNAL_SERVER_ERROR, "CV_DELETE_FAILED");
        }
    }

    @Override
    public void replaced(TenantId tenantId, String oldReference) {
        // The store takes part in the transaction. The disk does not, so there it waits until the new CV is saved for certain.
        if (!LocalCvStorage.owns(oldReference) || !TransactionSynchronizationManager.isSynchronizationActive()) {
            delete(tenantId, oldReference, "The applicant sent a newer CV");
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCommit() {
                try { disk.delete(oldReference); } catch (IOException e) { log.error("A replaced CV is still on disk: {}: {}", oldReference, e.getMessage()); }
            }
        });
    }

    static boolean owns(String reference) { return reference != null && reference.startsWith(PREFIX); }

    private static String key(String reference) { return reference.substring(PREFIX.length()); }

    /** The rule of the Document Service: infected is refused, and so is unscanned when a scan is required. */
    private void scan(byte[] bytes) {
        DocumentScanner.Status status;
        try { status = scanner.scan("cv.pdf", "application/pdf", bytes).status(); }
        catch (RuntimeException e) { status = DocumentScanner.Status.ERROR; }
        if (status == DocumentScanner.Status.INFECTED)
            throw new HandyFlowException("The file was refused: the malware scan found a problem with it", HttpStatus.BAD_REQUEST, "CV_INFECTED");
        if (scanRequired && status != DocumentScanner.Status.CLEAN)
            throw new HandyFlowException("The CV could not be scanned for malware, so it was not stored. Try again later", HttpStatus.SERVICE_UNAVAILABLE, "CV_NOT_SCANNED");
    }
}
