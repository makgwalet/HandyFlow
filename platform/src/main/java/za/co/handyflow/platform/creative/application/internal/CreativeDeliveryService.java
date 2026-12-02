package za.co.handyflow.platform.creative.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.HtmlUtils;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.creative.domain.model.*;
import za.co.handyflow.platform.creative.domain.repository.*;
import za.co.handyflow.platform.creative.dto.*;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.FileStorageService;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Delivery packages: final files shared with a client through a link that expires, can be extended and can be withdrawn. */
@Service
@RequiredArgsConstructor
@Slf4j
public class CreativeDeliveryService {

    private final CreDeliveryPackageRepository packageRepo;
    private final CreDeliveryItemRepository itemRepo;
    private final CreDeliverableRepository deliverableRepo;
    private final CreAssetRepository assetRepo;
    private final CreAssetVersionRepository assetVersionRepo;
    private final CreJobRepository jobRepo;
    private final FileStorageService fileStorage;
    private final EmailService emailService;
    private final JdbcTemplate jdbc;
    private final AuditTrailFacade auditTrail;

    @Value("${app.frontend.url:https://app.handyflow.co.za}")
    private String frontendUrl = "https://app.handyflow.co.za";

    // ── Staff ───────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<DeliveryResponse> list(TenantId tenantId, UUID jobId) {
        findJob(tenantId, jobId);
        return packageRepo.findByJobIdOrderByCreatedAtDesc(jobId).stream().map(p -> toResponse(p, itemRepo.findByPackageIdOrderBySortOrderAsc(p.getId()))).toList();
    }

    @Transactional
    public DeliveryResponse create(TenantId tenantId, UUID jobId, CreateDeliveryRequest req, UUID userId) {
        CreJob job = findJob(tenantId, jobId);
        if ("CANCELLED".equals(job.getStatus())) {
            throw new HandyFlowException("A cancelled job cannot be delivered.", HttpStatus.CONFLICT, "CREATIVE_DELIVERY_CLOSED");
        }
        Integer days = CreDeliveryRules.days(req.expiresInDays());
        if (days == null) {
            throw new HandyFlowException("The link can last from " + CreDeliveryRules.MIN_DAYS + " to " + CreDeliveryRules.MAX_DAYS + " days.", HttpStatus.BAD_REQUEST, "CREATIVE_DELIVERY_DAYS_INVALID");
        }
        List<UUID> deliverableIds = req.deliverableIds() == null ? List.of() : new ArrayList<>(new LinkedHashSet<>(req.deliverableIds()));
        List<CreateDeliveryRequest.AssetRef> assetRefs = req.assets() == null ? List.of() : req.assets();
        int count = deliverableIds.size() + assetRefs.size();
        if (count == 0) {
            throw new HandyFlowException("Choose at least one file to share.", HttpStatus.BAD_REQUEST, "CREATIVE_DELIVERY_EMPTY");
        }
        if (count > CreDeliveryRules.MAX_ITEMS) {
            throw new HandyFlowException("A package can hold up to " + CreDeliveryRules.MAX_ITEMS + " files.", HttpStatus.BAD_REQUEST, "CREATIVE_DELIVERY_TOO_MANY");
        }
        String email = blankToNull(req.recipientEmail());
        if (req.sendEmail() && email == null) {
            throw new HandyFlowException("Enter the client's email address to send the link.", HttpStatus.BAD_REQUEST, "CREATIVE_DELIVERY_NO_EMAIL");
        }

        CreDeliveryPackage pkg = CreDeliveryPackage.create(tenantId, jobId, req.title().trim(), blankToNull(req.message()), CreDeliveryRules.newToken(),
                CreDeliveryRules.expiry(Instant.now(), days), blankToNull(req.recipientName()), email, userId);
        List<CreDeliveryItem> items = new ArrayList<>();
        int order = 0;
        for (UUID did : deliverableIds) {
            CreDeliverable d = deliverableRepo.findById(did).filter(x -> jobId.equals(x.getJobId()) && tenantId.getValue().equals(x.getTenantId()))
                    .orElseThrow(() -> new ResourceNotFoundException("Deliverable", did.toString()));
            if (d.getStorageKey() == null) {
                throw new HandyFlowException("\"" + d.getFileName() + "\" is an older upload that cannot be shared by link. Upload it again first.", HttpStatus.BAD_REQUEST, "CREATIVE_DELIVERY_LEGACY_FILE");
            }
            items.add(CreDeliveryItem.ofDeliverable(tenantId, pkg.getId(), d.getId(), d.getStorageKey(), d.getFileName(), d.getFileSize() == null ? 0 : d.getFileSize(), d.getChecksum(), order++));
        }
        for (CreateDeliveryRequest.AssetRef ref : assetRefs) {
            assetRepo.findByIdAndTenantIdAndDeletedAtIsNull(ref.assetId(), tenantId).orElseThrow(() -> new ResourceNotFoundException("Asset", ref.assetId().toString()));
            CreAssetVersion v = assetVersionRepo.findByAssetIdAndVersionNumber(ref.assetId(), ref.versionNumber())
                    .orElseThrow(() -> new ResourceNotFoundException("Asset version", ref.assetId() + " v" + ref.versionNumber()));
            items.add(CreDeliveryItem.ofAsset(tenantId, pkg.getId(), ref.assetId(), v.getVersionNumber(), v.getStorageKey(), v.getFileName(), v.getFileSize(), v.getChecksum(), order++));
        }
        packageRepo.save(pkg);
        itemRepo.saveAll(items);
        audit(tenantId, "CREATIVE_DELIVERY_CREATED", pkg.getId(), Map.of("jobId", jobId.toString(), "files", String.valueOf(items.size()), "days", String.valueOf(days)));

        if (req.sendEmail()) {
            sendLinkEmail(tenantId, job, pkg);
            pkg.markSent();
            packageRepo.save(pkg);
            audit(tenantId, "CREATIVE_DELIVERY_SENT", pkg.getId(), Map.of("to", email));
        }
        return toResponse(pkg, items);
    }

    @Transactional
    public DeliveryResponse revoke(TenantId tenantId, UUID jobId, UUID packageId) {
        CreDeliveryPackage p = findPackage(tenantId, jobId, packageId);
        p.revoke();
        packageRepo.save(p);
        audit(tenantId, "CREATIVE_DELIVERY_REVOKED", packageId, Map.of("jobId", jobId.toString()));
        return toResponse(p, itemRepo.findByPackageIdOrderBySortOrderAsc(packageId));
    }

    /** Sets a new expiry counted from now. A withdrawn link stays withdrawn. */
    @Transactional
    public DeliveryResponse extend(TenantId tenantId, UUID jobId, UUID packageId, Integer expiresInDays) {
        CreDeliveryPackage p = findPackage(tenantId, jobId, packageId);
        if (p.getRevokedAt() != null) {
            throw new HandyFlowException("A withdrawn link cannot be extended. Make a new package.", HttpStatus.CONFLICT, "CREATIVE_DELIVERY_REVOKED");
        }
        Integer days = CreDeliveryRules.days(expiresInDays);
        if (days == null) {
            throw new HandyFlowException("The link can last from " + CreDeliveryRules.MIN_DAYS + " to " + CreDeliveryRules.MAX_DAYS + " days.", HttpStatus.BAD_REQUEST, "CREATIVE_DELIVERY_DAYS_INVALID");
        }
        p.extendTo(CreDeliveryRules.expiry(Instant.now(), days));
        packageRepo.save(p);
        audit(tenantId, "CREATIVE_DELIVERY_EXTENDED", packageId, Map.of("days", String.valueOf(days)));
        return toResponse(p, itemRepo.findByPackageIdOrderBySortOrderAsc(packageId));
    }

    // ── Client (no login, the token is the key) ─────────────────────────────

    @Transactional(readOnly = true)
    public PublicDeliveryResponse view(String token) {
        CreDeliveryPackage p = usable(token);
        return new PublicDeliveryResponse(fetchTenantName(p.getTenantId()), p.getTitle(), p.getMessage(), p.getExpiresAt(),
                itemRepo.findByPackageIdOrderBySortOrderAsc(p.getId()).stream().map(i -> new PublicDeliveryResponse.Item(i.getId(), i.getFileName(), i.getFileSize())).toList());
    }

    @Transactional
    public CreativeService.ProofFile download(String token, UUID itemId) {
        CreDeliveryPackage p = usable(token);
        CreDeliveryItem item = itemRepo.findById(itemId).filter(i -> p.getId().equals(i.getPackageId()))
                .orElseThrow(() -> new ResourceNotFoundException("File", itemId.toString()));
        byte[] bytes;
        try {
            bytes = fileStorage.retrieve(item.getStorageKey());
        } catch (java.io.IOException e) {
            log.error("Delivery file could not be read (key={}): {}", item.getStorageKey(), e.getMessage(), e);
            throw new HandyFlowException("The file could not be read.", HttpStatus.INTERNAL_SERVER_ERROR, "CREATIVE_FILE_UNREADABLE");
        }
        p.recordDownload();
        packageRepo.save(p);
        try {
            audit(p.getTenantId(), "CREATIVE_DELIVERY_DOWNLOADED", p.getId(), Map.of("file", item.getFileName()));
        } catch (RuntimeException e) {
            log.warn("Delivery download was not audited for package={}: {}", p.getId(), e.getMessage());
        }
        return new CreativeService.ProofFile(bytes, CreativeFileRules.safeContentType(item.getFileName()), item.getFileName());
    }

    // ── helpers ─────────────────────────────────────────────────────────────

    /** The package for a link that still works. An unknown token is a plain 404; a spent link says why, so the client knows to ask for a new one. */
    private CreDeliveryPackage usable(String token) {
        CreDeliveryPackage p = token == null || token.length() != 64 ? null : packageRepo.findByToken(token).orElse(null);
        if (p == null) throw new ResourceNotFoundException("Delivery", "link");
        String state = CreDeliveryRules.state(p.getExpiresAt(), p.getRevokedAt(), Instant.now());
        if ("REVOKED".equals(state)) {
            throw new HandyFlowException("This link has been withdrawn. Please ask for a new one.", HttpStatus.GONE, "CREATIVE_DELIVERY_REVOKED");
        }
        if ("EXPIRED".equals(state)) {
            throw new HandyFlowException("This link has expired. Please ask for a new one.", HttpStatus.GONE, "CREATIVE_DELIVERY_EXPIRED");
        }
        return p;
    }

    private CreJob findJob(TenantId tenantId, UUID jobId) {
        return jobRepo.findByIdAndTenantId(jobId, tenantId).filter(j -> j.getDeletedAt() == null)
                .orElseThrow(() -> new ResourceNotFoundException("Job", jobId.toString()));
    }

    private CreDeliveryPackage findPackage(TenantId tenantId, UUID jobId, UUID packageId) {
        findJob(tenantId, jobId);
        return packageRepo.findById(packageId).filter(p -> jobId.equals(p.getJobId()) && tenantId.equals(p.getTenantId()))
                .orElseThrow(() -> new ResourceNotFoundException("Delivery package", packageId.toString()));
    }

    private DeliveryResponse toResponse(CreDeliveryPackage p, List<CreDeliveryItem> items) {
        return new DeliveryResponse(p.getId(), p.getTitle(), p.getMessage(), CreDeliveryRules.state(p.getExpiresAt(), p.getRevokedAt(), Instant.now()), p.getExpiresAt(),
                p.getRevokedAt(), p.getSentAt(), p.getRecipientName(), p.getRecipientEmail(), p.getDownloadCount(), p.getLastDownloadedAt(), linkBase() + p.getToken(),
                p.getCreatedAt(), items.stream().map(i -> new DeliveryResponse.Item(i.getId(), i.getFileName(), i.getFileSize(), i.getChecksum(), i.getDeliverableId(),
                        i.getAssetId(), i.getAssetVersion())).toList());
    }

    private void sendLinkEmail(TenantId tenantId, CreJob job, CreDeliveryPackage p) {
        String company = HtmlUtils.htmlEscape(fetchTenantName(tenantId));
        String greeting = p.getRecipientName() == null ? "Hello" : "Hello " + HtmlUtils.htmlEscape(p.getRecipientName());
        String note = p.getMessage() == null ? "" : "<p>" + HtmlUtils.htmlEscape(p.getMessage()).replace("\n", "<br/>") + "</p>";
        String link = linkBase() + p.getToken();
        String html = "<div style=\"font-family:Arial,sans-serif;max-width:560px\"><p>" + greeting + ",</p>"
                + "<p>" + company + " has shared your files: <strong>" + HtmlUtils.htmlEscape(p.getTitle()) + "</strong>.</p>" + note
                + "<p><a href=\"" + HtmlUtils.htmlEscape(link) + "\" style=\"background:#2563eb;color:#fff;padding:10px 16px;border-radius:6px;text-decoration:none\">Download your files</a></p>"
                + "<p style=\"color:#666;font-size:12px\">This link works until " + p.getExpiresAt().toString().substring(0, 10) + ".</p></div>";
        emailService.send(p.getRecipientEmail(), p.getTitle() + " — your files from " + fetchTenantName(tenantId), html);
    }

    private String linkBase() {
        String base = frontendUrl == null || frontendUrl.isBlank() ? "https://app.handyflow.co.za" : frontendUrl.trim().replaceAll("/+$", "");
        return base + "/creative/delivery/";
    }

    private String fetchTenantName(TenantId tenantId) {
        try {
            return jdbc.queryForObject("SELECT name FROM tenants WHERE id = ?", String.class, tenantId.getValue());
        } catch (Exception e) { return "HandyFlow"; }
    }

    private void audit(TenantId tenantId, String action, UUID id, Map<String, ?> after) {
        auditTrail.record(tenantId, action, "CREATIVE_DELIVERY", id, null, after);
    }

    private static String blankToNull(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
