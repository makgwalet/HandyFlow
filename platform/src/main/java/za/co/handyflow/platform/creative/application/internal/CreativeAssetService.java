package za.co.handyflow.platform.creative.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.crm.CrmFacade;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.FileStorageService;
import za.co.handyflow.platform.creative.domain.model.CreAsset;
import za.co.handyflow.platform.creative.domain.model.CreAssetVersion;
import za.co.handyflow.platform.creative.domain.repository.CreAssetRepository;
import za.co.handyflow.platform.creative.domain.repository.CreAssetVersionRepository;
import za.co.handyflow.platform.creative.domain.repository.CreJobRepository;
import za.co.handyflow.platform.creative.dto.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The asset library: named assets whose files are kept as numbered, never-changed versions. */
@Service
@RequiredArgsConstructor
@Slf4j
public class CreativeAssetService {

    private static final int LIST_LIMIT = 500;

    private final CreAssetRepository assetRepo;
    private final CreAssetVersionRepository versionRepo;
    private final CreJobRepository jobRepo;
    private final FileStorageService fileStorage;
    private final AuditTrailFacade auditTrail;

    @Autowired(required = false)
    private CrmFacade crm;

    @Transactional(readOnly = true)
    public List<AssetResponse> list(TenantId tenantId, String q, String tag, String kind, UUID jobId, UUID customerId) {
        String wantTag = tag == null || tag.isBlank() ? null : tag.trim().toLowerCase(java.util.Locale.ROOT);
        return assetRepo.findByTenantIdAndDeletedAtIsNullOrderByUpdatedAtDesc(tenantId, PageRequest.of(0, LIST_LIMIT)).stream()
                .filter(a -> CreAssetRules.matches(q, a.getName(), a.getDescription(), a.getTags()))
                .filter(a -> wantTag == null || CreAssetRules.splitTags(a.getTags()).contains(wantTag))
                .filter(a -> kind == null || kind.isBlank() || kind.equalsIgnoreCase(a.getKind()))
                .filter(a -> jobId == null || jobId.equals(a.getJobId()))
                .filter(a -> customerId == null || customerId.equals(a.getCustomerId()))
                .map(a -> toResponse(a, versionRepo.findByAssetIdAndVersionNumber(a.getId(), a.getCurrentVersion()).orElse(null), List.of()))
                .toList();
    }

    @Transactional(readOnly = true)
    public AssetResponse get(TenantId tenantId, UUID id) {
        CreAsset a = find(tenantId, id);
        List<CreAssetVersion> versions = versionRepo.findByAssetIdOrderByVersionNumberDesc(id);
        return toResponse(a, versions.isEmpty() ? null : versions.get(0), versions);
    }

    @Transactional
    public AssetResponse create(TenantId tenantId, CreateAssetRequest req, UUID userId) {
        String kind = CreAssetRules.kind(req.fileName());
        if (kind == null) {
            throw new HandyFlowException("That file type is not accepted. Use " + CreativeFileRules.ACCEPTED_LIST + ".", HttpStatus.BAD_REQUEST, "CREATIVE_FILE_REJECTED");
        }
        List<String> tags = tagsOrThrow(req.tags());
        checkLinks(tenantId, req.jobId(), req.customerId());
        CreAsset a = CreAsset.create(tenantId, req.name().trim(), blankToNull(req.description()), kind, CreAssetRules.joinTags(tags), req.jobId(), req.customerId(), userId);
        CreAssetVersion v = storeVersion(tenantId, a.getId(), 1, req.fileName(), req.fileBase64(), req.note(), userId);
        try {
            assetRepo.save(a);
            versionRepo.save(v);
        } catch (RuntimeException e) {
            discard(v.getStorageKey());
            throw e;
        }
        auditTrail.record(tenantId, "CREATIVE_ASSET_CREATED", "CREATIVE_ASSET", a.getId(), null, Map.of("name", a.getName(), "kind", kind));
        return toResponse(a, v, List.of(v));
    }

    @Transactional
    public AssetResponse update(TenantId tenantId, UUID id, UpdateAssetRequest req) {
        CreAsset a = find(tenantId, id);
        List<String> clear = req.clearFields() == null ? List.of() : req.clearFields();
        String name = req.name() != null && !req.name().isBlank() ? req.name().trim() : a.getName();
        String description = clear.contains("description") ? null : req.description() != null ? blankToNull(req.description()) : a.getDescription();
        String tags = clear.contains("tags") ? null : req.tags() != null ? CreAssetRules.joinTags(tagsOrThrow(req.tags())) : a.getTags();
        UUID jobId = clear.contains("job") ? null : req.jobId() != null ? req.jobId() : a.getJobId();
        UUID customerId = clear.contains("customer") ? null : req.customerId() != null ? req.customerId() : a.getCustomerId();
        checkLinks(tenantId, req.jobId(), req.customerId());
        a.update(name, description, tags, jobId, customerId);
        assetRepo.save(a);
        auditTrail.record(tenantId, "CREATIVE_ASSET_UPDATED", "CREATIVE_ASSET", id, null, Map.of("name", name));
        return get(tenantId, id);
    }

    @Transactional
    public AssetResponse addVersion(TenantId tenantId, UUID id, AddAssetVersionRequest req, UUID userId) {
        CreAsset a = assetRepo.findWithLockByIdAndTenantIdAndDeletedAtIsNull(id, tenantId).orElseThrow(() -> new ResourceNotFoundException("Asset", id.toString()));
        if (!CreAssetRules.sameKind(a.getKind(), req.fileName())) {
            throw new HandyFlowException("A new version of this " + a.getKind().toLowerCase() + " must also be a " + a.getKind().toLowerCase() + " file.",
                    HttpStatus.BAD_REQUEST, "CREATIVE_ASSET_KIND_MISMATCH");
        }
        int next = a.nextVersion();
        CreAssetVersion v = storeVersion(tenantId, id, next, req.fileName(), req.fileBase64(), req.note(), userId);
        try {
            assetRepo.save(a);
            versionRepo.save(v);
        } catch (RuntimeException e) {
            discard(v.getStorageKey());
            throw e;
        }
        auditTrail.record(tenantId, "CREATIVE_ASSET_VERSION_ADDED", "CREATIVE_ASSET", id, null, Map.of("version", String.valueOf(next), "checksum", v.getChecksum()));
        return get(tenantId, id);
    }

    @Transactional
    public CreativeService.ProofFile file(TenantId tenantId, UUID id, int versionNumber) {
        find(tenantId, id);
        CreAssetVersion v = versionRepo.findByAssetIdAndVersionNumber(id, versionNumber)
                .orElseThrow(() -> new ResourceNotFoundException("Asset version", id + " v" + versionNumber));
        byte[] bytes;
        try {
            bytes = fileStorage.retrieve(v.getStorageKey());
        } catch (java.io.IOException e) {
            log.error("Asset file could not be read (key={}): {}", v.getStorageKey(), e.getMessage(), e);
            throw new HandyFlowException("The file could not be read.", HttpStatus.INTERNAL_SERVER_ERROR, "CREATIVE_FILE_UNREADABLE");
        }
        auditTrail.record(tenantId, "CREATIVE_ASSET_DOWNLOADED", "CREATIVE_ASSET", id, null, Map.of("version", String.valueOf(versionNumber)));
        return new CreativeService.ProofFile(bytes, CreativeFileRules.safeContentType(v.getFileName()), v.getFileName());
    }

    /** Removes the asset from the library. Its stored files are kept. */
    @Transactional
    public void delete(TenantId tenantId, UUID id) {
        CreAsset a = find(tenantId, id);
        a.markDeleted();
        assetRepo.save(a);
        auditTrail.record(tenantId, "CREATIVE_ASSET_DELETED", "CREATIVE_ASSET", id, null, null);
    }

    // ── helpers ─────────────────────────────────────────────────────────────

    private CreAssetVersion storeVersion(TenantId tenantId, UUID assetId, int number, String fileName, String base64, String note, UUID userId) {
        byte[] bytes = CreativeFileRules.decode(base64);
        String problem = CreativeFileRules.problem(fileName, bytes);
        if (problem != null) {
            throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "CREATIVE_FILE_REJECTED");
        }
        String contentType = CreativeFileRules.contentTypeFor(fileName);
        try {
            String key = fileStorage.store("creative/" + tenantId.getValue() + "/assets/" + assetId, fileName, contentType, bytes);
            return CreAssetVersion.create(tenantId, assetId, number, key, sha256(bytes), fileName, contentType, bytes.length, blankToNull(note), userId);
        } catch (java.io.IOException e) {
            log.error("Asset file could not be stored for asset={}: {}", assetId, e.getMessage(), e);
            throw new HandyFlowException("The file could not be saved. Try again.", HttpStatus.INTERNAL_SERVER_ERROR, "CREATIVE_FILE_STORAGE_FAILED");
        }
    }

    private void discard(String key) {
        try {
            fileStorage.delete(key);
        } catch (Exception e) {
            log.warn("Could not remove orphaned asset file {}: {}", key, e.getMessage());
        }
    }

    private static List<String> tagsOrThrow(List<String> raw) {
        List<String> tags = CreAssetRules.normaliseTags(raw);
        if (tags == null) {
            throw new HandyFlowException("Use up to " + CreAssetRules.MAX_TAGS + " tags of letters, numbers, dashes or underscores, each up to "
                    + CreAssetRules.MAX_TAG_LENGTH + " characters.", HttpStatus.BAD_REQUEST, "CREATIVE_ASSET_TAGS_INVALID");
        }
        return tags;
    }

    private void checkLinks(TenantId tenantId, UUID jobId, UUID customerId) {
        if (jobId != null && jobRepo.findByIdAndTenantId(jobId, tenantId).filter(j -> j.getDeletedAt() == null).isEmpty()) {
            throw new ResourceNotFoundException("Job", jobId.toString());
        }
        if (customerId != null && crm != null && !crm.customerExists(tenantId, customerId)) {
            throw new HandyFlowException("That customer was not found.", HttpStatus.BAD_REQUEST, "CREATIVE_CUSTOMER_NOT_FOUND");
        }
    }

    private CreAsset find(TenantId tenantId, UUID id) {
        return assetRepo.findByIdAndTenantIdAndDeletedAtIsNull(id, tenantId).orElseThrow(() -> new ResourceNotFoundException("Asset", id.toString()));
    }

    private static AssetResponse toResponse(CreAsset a, CreAssetVersion current, List<CreAssetVersion> versions) {
        return new AssetResponse(a.getId(), a.getName(), a.getDescription(), a.getKind(), CreAssetRules.splitTags(a.getTags()), a.getJobId(), a.getCustomerId(),
                a.getCurrentVersion(), current == null ? null : current.getFileName(), current == null ? 0 : current.getFileSize(), a.getCreatedAt(), a.getUpdatedAt(),
                versions.stream().map(v -> new AssetResponse.Version(v.getVersionNumber(), v.getFileName(), v.getContentType(), v.getFileSize(), v.getChecksum(),
                        v.getNote(), v.getUploadedBy(), v.getCreatedAt())).toList());
    }

    private static String blankToNull(String s) { return s == null || s.isBlank() ? null : s.trim(); }

    private static String sha256(byte[] bytes) {
        try {
            return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
