package za.co.handyflow.platform.creative.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.creative.domain.model.*;
import za.co.handyflow.platform.creative.domain.repository.*;
import za.co.handyflow.platform.creative.dto.CreateDeliveryRequest;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.FileStorageService;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CreativeDeliveryServiceTest {

    @Mock private CreDeliveryPackageRepository packageRepo;
    @Mock private CreDeliveryItemRepository itemRepo;
    @Mock private CreDeliverableRepository deliverableRepo;
    @Mock private CreAssetRepository assetRepo;
    @Mock private CreAssetVersionRepository assetVersionRepo;
    @Mock private CreJobRepository jobRepo;
    @Mock private FileStorageService fileStorage;
    @Mock private EmailService emailService;
    @Mock private JdbcTemplate jdbc;
    @Mock private AuditTrailFacade auditTrail;

    private static final TenantId MINE = TenantId.of(UUID.randomUUID());
    private final List<CreDeliveryItem> items = new ArrayList<>();

    private CreativeDeliveryService service() {
        lenient().when(itemRepo.findByPackageIdOrderBySortOrderAsc(any())).thenAnswer(i -> List.copyOf(items));
        return new CreativeDeliveryService(packageRepo, itemRepo, deliverableRepo, assetRepo, assetVersionRepo, jobRepo, fileStorage, emailService, jdbc, auditTrail);
    }

    private CreJob job() {
        CreJob j = CreJob.create(MINE, null, "Client", null, "Logo", "OTHER", null, null, null, null, null, null, null, null, UUID.randomUUID());
        when(jobRepo.findByIdAndTenantId(j.getId(), MINE)).thenReturn(Optional.of(j));
        return j;
    }

    private CreDeliverable deliverable(UUID jobId, String key) {
        CreDeliverable d = CreDeliverable.createStored(jobId, MINE.getValue(), key, "abc", "final.pdf", "application/pdf", 100L, null, null);
        lenient().when(deliverableRepo.findById(d.getId())).thenReturn(Optional.of(d));
        return d;
    }

    private static CreateDeliveryRequest req(List<UUID> deliverables, List<CreateDeliveryRequest.AssetRef> assets, Integer days, String email, boolean send) {
        return new CreateDeliveryRequest("Final files", "Thanks", days, deliverables, assets, "Sam", email, send);
    }

    private CreDeliveryPackage pkg(UUID jobId, Instant expires) {
        CreDeliveryPackage p = CreDeliveryPackage.create(MINE, jobId, "Final", null, CreDeliveryRules.newToken(), expires, null, null, null);
        lenient().when(packageRepo.findByToken(p.getToken())).thenReturn(Optional.of(p));
        lenient().when(packageRepo.findById(p.getId())).thenReturn(Optional.of(p));
        return p;
    }

    @Test @DisplayName("a package pins deliverable files, gets a 64 character token and a 14 day expiry by default")
    void create() {
        CreativeDeliveryService s = service();
        CreJob j = job();
        CreDeliverable d = deliverable(j.getId(), "k1");

        var r = s.create(MINE, j.getId(), req(List.of(d.getId()), null, null, null, false), UUID.randomUUID());

        ArgumentCaptor<CreDeliveryPackage> p = ArgumentCaptor.forClass(CreDeliveryPackage.class);
        verify(packageRepo).save(p.capture());
        assertThat(p.getValue().getToken()).hasSize(64);
        assertThat(p.getValue().getExpiresAt()).isBetween(Instant.now().plus(13, ChronoUnit.DAYS), Instant.now().plus(15, ChronoUnit.DAYS));
        assertThat(r.state()).isEqualTo("ACTIVE");
        assertThat(r.link()).endsWith("/creative/delivery/" + p.getValue().getToken());
        verify(emailService, never()).send(anyString(), anyString(), anyString());
    }

    @Test @DisplayName("an asset version is pinned with its own file, and an asset that is not the company's is refused")
    void assetVersion() {
        CreativeDeliveryService s = service();
        CreJob j = job();
        UUID assetId = UUID.randomUUID();
        CreAsset a = CreAsset.create(MINE, "Logo", null, "IMAGE", null, null, null, null);
        when(assetRepo.findByIdAndTenantIdAndDeletedAtIsNull(assetId, MINE)).thenReturn(Optional.of(a));
        CreAssetVersion v = CreAssetVersion.create(MINE, assetId, 2, "asset-key", "sum", "logo.png", "image/png", 55, null, null);
        when(assetVersionRepo.findByAssetIdAndVersionNumber(assetId, 2)).thenReturn(Optional.of(v));

        s.create(MINE, j.getId(), req(null, List.of(new CreateDeliveryRequest.AssetRef(assetId, 2)), 7, null, false), null);

        ArgumentCaptor<List<CreDeliveryItem>> saved = ArgumentCaptor.forClass(List.class);
        verify(itemRepo).saveAll(saved.capture());
        assertThat(saved.getValue()).hasSize(1);
        assertThat(saved.getValue().get(0).getStorageKey()).isEqualTo("asset-key");
        assertThat(saved.getValue().get(0).getAssetVersion()).isEqualTo(2);

        UUID other = UUID.randomUUID();
        when(assetRepo.findByIdAndTenantIdAndDeletedAtIsNull(other, MINE)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> s.create(MINE, j.getId(), req(null, List.of(new CreateDeliveryRequest.AssetRef(other, 1)), null, null, false), null))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test @DisplayName("another job's deliverable and an old base64 upload are refused")
    void deliverableChecks() {
        CreativeDeliveryService s = service();
        CreJob j = job();
        CreDeliverable otherJobs = deliverable(UUID.randomUUID(), "k");
        CreDeliverable legacy = deliverable(j.getId(), null);

        assertThatThrownBy(() -> s.create(MINE, j.getId(), req(List.of(otherJobs.getId()), null, null, null, false), null)).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> s.create(MINE, j.getId(), req(List.of(legacy.getId()), null, null, null, false), null))
                .isInstanceOfSatisfying(HandyFlowException.class, e -> assertThat(e.getErrorCode()).isEqualTo("CREATIVE_DELIVERY_LEGACY_FILE"));
        verify(packageRepo, never()).save(any());
    }

    @Test @DisplayName("no files, bad days, missing email for sending, and a cancelled job are all refused")
    void validation() {
        CreativeDeliveryService s = service();
        CreJob j = job();
        CreDeliverable d = deliverable(j.getId(), "k");

        assertThatThrownBy(() -> s.create(MINE, j.getId(), req(List.of(), null, null, null, false), null))
                .isInstanceOfSatisfying(HandyFlowException.class, e -> assertThat(e.getErrorCode()).isEqualTo("CREATIVE_DELIVERY_EMPTY"));
        assertThatThrownBy(() -> s.create(MINE, j.getId(), req(List.of(d.getId()), null, 91, null, false), null))
                .isInstanceOfSatisfying(HandyFlowException.class, e -> assertThat(e.getErrorCode()).isEqualTo("CREATIVE_DELIVERY_DAYS_INVALID"));
        assertThatThrownBy(() -> s.create(MINE, j.getId(), req(List.of(d.getId()), null, null, null, true), null))
                .isInstanceOfSatisfying(HandyFlowException.class, e -> assertThat(e.getErrorCode()).isEqualTo("CREATIVE_DELIVERY_NO_EMAIL"));
        j.cancel();
        assertThatThrownBy(() -> s.create(MINE, j.getId(), req(List.of(d.getId()), null, null, null, false), null))
                .isInstanceOfSatisfying(HandyFlowException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.CONFLICT));
        verify(packageRepo, never()).save(any());
    }

    @Test @DisplayName("sending emails the link, escapes the client's text, and records when it was sent")
    void sendEmail() {
        CreativeDeliveryService s = service();
        CreJob j = job();
        CreDeliverable d = deliverable(j.getId(), "k");
        var request = new CreateDeliveryRequest("Final <b>files</b>", "Hi <script>x</script>", 7, List.of(d.getId()), null, "Sam <i>", "sam@client.test", true);

        var r = s.create(MINE, j.getId(), request, null);

        ArgumentCaptor<String> html = ArgumentCaptor.forClass(String.class);
        verify(emailService).send(eq("sam@client.test"), anyString(), html.capture());
        assertThat(html.getValue()).contains(r.link()).doesNotContain("<script>").doesNotContain("<i>").contains("&lt;script&gt;");
        assertThat(r.sentAt()).isNotNull();
    }

    @Test @DisplayName("a link that works shows the files and a download counts and returns the pinned bytes")
    void clientDownload() throws Exception {
        CreativeDeliveryService s = service();
        CreDeliveryPackage p = pkg(UUID.randomUUID(), Instant.now().plus(1, ChronoUnit.DAYS));
        CreDeliveryItem i = CreDeliveryItem.ofDeliverable(MINE, p.getId(), UUID.randomUUID(), "k9", "final.pdf", 3, "x", 0);
        items.add(i);
        lenient().when(itemRepo.findById(i.getId())).thenReturn(Optional.of(i));
        when(fileStorage.retrieve("k9")).thenReturn(new byte[]{1, 2, 3});

        assertThat(s.view(p.getToken()).items()).hasSize(1);
        var f = s.download(p.getToken(), i.getId());

        assertThat(f.content()).containsExactly(1, 2, 3);
        assertThat(f.contentType()).isEqualTo("application/pdf");
        assertThat(p.getDownloadCount()).isEqualTo(1);
        assertThat(p.getLastDownloadedAt()).isNotNull();
    }

    @Test @DisplayName("an expired link answers 410 and a withdrawn link answers 410, with different reasons")
    void spentLinks() {
        CreativeDeliveryService s = service();
        CreDeliveryPackage expired = pkg(UUID.randomUUID(), Instant.now().minusSeconds(60));
        CreDeliveryPackage revoked = pkg(UUID.randomUUID(), Instant.now().plus(5, ChronoUnit.DAYS));
        revoked.revoke();

        assertThatThrownBy(() -> s.view(expired.getToken())).isInstanceOfSatisfying(HandyFlowException.class, e -> {
            assertThat(e.getStatus()).isEqualTo(HttpStatus.GONE);
            assertThat(e.getErrorCode()).isEqualTo("CREATIVE_DELIVERY_EXPIRED");
        });
        assertThatThrownBy(() -> s.download(revoked.getToken(), UUID.randomUUID())).isInstanceOfSatisfying(HandyFlowException.class, e -> {
            assertThat(e.getStatus()).isEqualTo(HttpStatus.GONE);
            assertThat(e.getErrorCode()).isEqualTo("CREATIVE_DELIVERY_REVOKED");
        });
        assertThat(expired.getDownloadCount()).isZero();
    }

    @Test @DisplayName("an unknown or wrongly sized token is a plain 404, and a file of another package is not found")
    void unknown() {
        CreativeDeliveryService s = service();
        assertThatThrownBy(() -> s.view("nope")).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> s.view(null)).isInstanceOf(ResourceNotFoundException.class);
        String unknownToken = CreDeliveryRules.newToken();
        when(packageRepo.findByToken(unknownToken)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> s.view(unknownToken)).isInstanceOf(ResourceNotFoundException.class);

        CreDeliveryPackage p = pkg(UUID.randomUUID(), Instant.now().plus(1, ChronoUnit.DAYS));
        CreDeliveryItem foreign = CreDeliveryItem.ofDeliverable(MINE, UUID.randomUUID(), UUID.randomUUID(), "k", "a.pdf", 1, null, 0);
        when(itemRepo.findById(foreign.getId())).thenReturn(Optional.of(foreign));
        assertThatThrownBy(() -> s.download(p.getToken(), foreign.getId())).isInstanceOf(ResourceNotFoundException.class);
        assertThat(p.getDownloadCount()).isZero();
    }

    @Test @DisplayName("revoking stops the link; extending a withdrawn link is refused; extending an active one moves the expiry")
    void revokeAndExtend() {
        CreativeDeliveryService s = service();
        CreJob j = job();
        CreDeliveryPackage p = pkg(j.getId(), Instant.now().plus(1, ChronoUnit.DAYS));

        var extended = s.extend(MINE, j.getId(), p.getId(), 30);
        assertThat(extended.expiresAt()).isAfter(Instant.now().plus(29, ChronoUnit.DAYS));

        var revoked = s.revoke(MINE, j.getId(), p.getId());
        assertThat(revoked.state()).isEqualTo("REVOKED");
        assertThatThrownBy(() -> s.extend(MINE, j.getId(), p.getId(), 30))
                .isInstanceOfSatisfying(HandyFlowException.class, e -> assertThat(e.getErrorCode()).isEqualTo("CREATIVE_DELIVERY_REVOKED"));
    }

    @Test @DisplayName("another job's package, and another company's job, are not found")
    void ownership() {
        CreativeDeliveryService s = service();
        CreJob j = job();
        CreDeliveryPackage otherJobs = pkg(UUID.randomUUID(), Instant.now().plus(1, ChronoUnit.DAYS));
        assertThatThrownBy(() -> s.revoke(MINE, j.getId(), otherJobs.getId())).isInstanceOf(ResourceNotFoundException.class);

        UUID jobId = UUID.randomUUID();
        when(jobRepo.findByIdAndTenantId(jobId, MINE)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> s.list(MINE, jobId)).isInstanceOf(ResourceNotFoundException.class);
    }
}
