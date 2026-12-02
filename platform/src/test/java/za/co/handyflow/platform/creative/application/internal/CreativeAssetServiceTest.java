package za.co.handyflow.platform.creative.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.creative.domain.model.CreAsset;
import za.co.handyflow.platform.creative.domain.model.CreAssetVersion;
import za.co.handyflow.platform.creative.domain.repository.CreAssetRepository;
import za.co.handyflow.platform.creative.domain.repository.CreAssetVersionRepository;
import za.co.handyflow.platform.creative.domain.repository.CreJobRepository;
import za.co.handyflow.platform.creative.dto.AddAssetVersionRequest;
import za.co.handyflow.platform.creative.dto.CreateAssetRequest;
import za.co.handyflow.platform.creative.dto.UpdateAssetRequest;
import za.co.handyflow.platform.shared.FileStorageService;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.ArrayList;
import java.util.Base64;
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
class CreativeAssetServiceTest {

    @Mock private CreAssetRepository assetRepo;
    @Mock private CreAssetVersionRepository versionRepo;
    @Mock private CreJobRepository jobRepo;
    @Mock private FileStorageService fileStorage;
    @Mock private AuditTrailFacade auditTrail;

    private static final TenantId MINE = TenantId.of(UUID.randomUUID());
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3, 4};
    private static final String PNG64 = Base64.getEncoder().encodeToString(PNG);

    private CreativeAssetService service() throws Exception {
        lenient().when(fileStorage.store(anyString(), anyString(), anyString(), any())).thenReturn("creative/key-1");
        return new CreativeAssetService(assetRepo, versionRepo, jobRepo, fileStorage, auditTrail);
    }

    private CreAsset asset() {
        CreAsset a = CreAsset.create(MINE, "Logo", null, "IMAGE", null, null, null, UUID.randomUUID());
        lenient().when(assetRepo.findByIdAndTenantIdAndDeletedAtIsNull(a.getId(), MINE)).thenReturn(Optional.of(a));
        lenient().when(assetRepo.findWithLockByIdAndTenantIdAndDeletedAtIsNull(a.getId(), MINE)).thenReturn(Optional.of(a));
        return a;
    }

    private static CreateAssetRequest create(String file, String b64) {
        return new CreateAssetRequest(" Main logo ", null, List.of("Brand", "brand"), null, null, file, b64, null);
    }

    @Test @DisplayName("creating stores the file, saves version 1 with its checksum and cleans the tags")
    void createStoresVersionOne() throws Exception {
        CreativeAssetService s = service();
        var r = s.create(MINE, create("logo.png", PNG64), UUID.randomUUID());

        ArgumentCaptor<CreAssetVersion> v = ArgumentCaptor.forClass(CreAssetVersion.class);
        verify(versionRepo).save(v.capture());
        assertThat(v.getValue().getVersionNumber()).isEqualTo(1);
        assertThat(v.getValue().getStorageKey()).isEqualTo("creative/key-1");
        assertThat(v.getValue().getChecksum()).hasSize(64);
        assertThat(v.getValue().getContentType()).isEqualTo("image/png");
        assertThat(r.name()).isEqualTo("Main logo");
        assertThat(r.kind()).isEqualTo("IMAGE");
        assertThat(r.tags()).containsExactly("brand");
        assertThat(r.versions()).hasSize(1);
    }

    @Test @DisplayName("a file whose contents do not match its extension is refused and nothing is stored")
    void badFile() throws Exception {
        CreativeAssetService s = service();
        String fake = Base64.getEncoder().encodeToString("not a png at all".getBytes());
        assertThatThrownBy(() -> s.create(MINE, create("logo.png", fake), null))
                .isInstanceOfSatisfying(HandyFlowException.class, e -> assertThat(e.getErrorCode()).isEqualTo("CREATIVE_FILE_REJECTED"));
        assertThatThrownBy(() -> s.create(MINE, create("run.exe", PNG64), null)).isInstanceOf(HandyFlowException.class);
        verify(fileStorage, never()).store(anyString(), anyString(), anyString(), any());
        verify(assetRepo, never()).save(any());
    }

    @Test @DisplayName("invalid tags are refused with 400")
    void badTags() throws Exception {
        CreativeAssetService s = service();
        var req = new CreateAssetRequest("x", null, List.of("bad!"), null, null, "a.png", PNG64, null);
        assertThatThrownBy(() -> s.create(MINE, req, null))
                .isInstanceOfSatisfying(HandyFlowException.class, e -> assertThat(e.getErrorCode()).isEqualTo("CREATIVE_ASSET_TAGS_INVALID"));
    }

    @Test @DisplayName("a job from another company cannot be linked")
    void otherJob() throws Exception {
        CreativeAssetService s = service();
        UUID job = UUID.randomUUID();
        when(jobRepo.findByIdAndTenantId(job, MINE)).thenReturn(Optional.empty());
        var req = new CreateAssetRequest("x", null, null, job, null, "a.png", PNG64, null);
        assertThatThrownBy(() -> s.create(MINE, req, null)).isInstanceOf(ResourceNotFoundException.class);
        verify(fileStorage, never()).store(anyString(), anyString(), anyString(), any());
    }

    @Test @DisplayName("a new version takes the next number and leaves earlier versions alone")
    void newVersion() throws Exception {
        CreativeAssetService s = service();
        CreAsset a = asset();
        when(versionRepo.findByAssetIdOrderByVersionNumberDesc(a.getId())).thenReturn(new ArrayList<>());

        s.addVersion(MINE, a.getId(), new AddAssetVersionRequest("logo-v2.png", PNG64, " bigger "), UUID.randomUUID());

        ArgumentCaptor<CreAssetVersion> v = ArgumentCaptor.forClass(CreAssetVersion.class);
        verify(versionRepo).save(v.capture());
        assertThat(v.getValue().getVersionNumber()).isEqualTo(2);
        assertThat(v.getValue().getNote()).isEqualTo("bigger");
        assertThat(a.getCurrentVersion()).isEqualTo(2);
    }

    @Test @DisplayName("a version of a different kind of file is refused")
    void kindMismatch() throws Exception {
        CreativeAssetService s = service();
        CreAsset a = asset();
        assertThatThrownBy(() -> s.addVersion(MINE, a.getId(), new AddAssetVersionRequest("logo.pdf", PNG64, null), null))
                .isInstanceOfSatisfying(HandyFlowException.class, e -> {
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(e.getErrorCode()).isEqualTo("CREATIVE_ASSET_KIND_MISMATCH");
                });
        assertThat(a.getCurrentVersion()).isEqualTo(1);
        verify(versionRepo, never()).save(any());
    }

    @Test @DisplayName("if saving fails after the file was stored, the stored file is removed")
    void orphanCleanup() throws Exception {
        CreativeAssetService s = service();
        when(assetRepo.save(any())).thenThrow(new RuntimeException("db down"));
        assertThatThrownBy(() -> s.create(MINE, create("logo.png", PNG64), null)).isInstanceOf(RuntimeException.class);
        verify(fileStorage).delete("creative/key-1");
    }

    @Test @DisplayName("another company's asset is not found, for reading, versions, files and delete")
    void otherTenant() throws Exception {
        CreativeAssetService s = service();
        UUID id = UUID.randomUUID();
        when(assetRepo.findByIdAndTenantIdAndDeletedAtIsNull(id, MINE)).thenReturn(Optional.empty());
        when(assetRepo.findWithLockByIdAndTenantIdAndDeletedAtIsNull(id, MINE)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> s.get(MINE, id)).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> s.addVersion(MINE, id, new AddAssetVersionRequest("a.png", PNG64, null), null)).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> s.file(MINE, id, 1)).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> s.delete(MINE, id)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test @DisplayName("downloading a version returns its bytes with a type from the file name and is audited")
    void download() throws Exception {
        CreativeAssetService s = service();
        CreAsset a = asset();
        CreAssetVersion v = CreAssetVersion.create(MINE, a.getId(), 1, "k1", "abc", "logo.png", "image/png", 12, null, null);
        when(versionRepo.findByAssetIdAndVersionNumber(a.getId(), 1)).thenReturn(Optional.of(v));
        when(fileStorage.retrieve("k1")).thenReturn(PNG);

        var f = s.file(MINE, a.getId(), 1);

        assertThat(f.content()).isEqualTo(PNG);
        assertThat(f.contentType()).isEqualTo("image/png");
        verify(auditTrail).record(eq(MINE), eq("CREATIVE_ASSET_DOWNLOADED"), eq("CREATIVE_ASSET"), eq(a.getId()), any(), any());
        when(versionRepo.findByAssetIdAndVersionNumber(a.getId(), 9)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> s.file(MINE, a.getId(), 9)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test @DisplayName("update changes only what is sent; clearFields empties the named ones")
    void update() throws Exception {
        CreativeAssetService s = service();
        CreAsset a = CreAsset.create(MINE, "Logo", "old", "IMAGE", "a,b", null, null, null);
        lenient().when(assetRepo.findByIdAndTenantIdAndDeletedAtIsNull(a.getId(), MINE)).thenReturn(Optional.of(a));
        when(versionRepo.findByAssetIdOrderByVersionNumberDesc(a.getId())).thenReturn(List.of());

        s.update(MINE, a.getId(), new UpdateAssetRequest("New name", null, null, null, null, null));
        assertThat(a.getName()).isEqualTo("New name");
        assertThat(a.getDescription()).isEqualTo("old");
        assertThat(a.getTags()).isEqualTo("a,b");

        s.update(MINE, a.getId(), new UpdateAssetRequest(null, null, null, null, null, List.of("description", "tags")));
        assertThat(a.getDescription()).isNull();
        assertThat(a.getTags()).isNull();
        assertThat(a.getName()).isEqualTo("New name");
    }

    @Test @DisplayName("deleting hides the asset and keeps its files")
    void delete() throws Exception {
        CreativeAssetService s = service();
        CreAsset a = asset();
        s.delete(MINE, a.getId());
        assertThat(a.getDeletedAt()).isNotNull();
        verify(fileStorage, never()).delete(anyString());
    }

    @Test @DisplayName("list filters by text, tag, kind and job")
    void list() throws Exception {
        CreativeAssetService s = service();
        UUID job = UUID.randomUUID();
        CreAsset logo = CreAsset.create(MINE, "Logo", null, "IMAGE", "brand,web", job, null, null);
        CreAsset reel = CreAsset.create(MINE, "Showreel", null, "VIDEO", "web", null, null, null);
        when(assetRepo.findByTenantIdAndDeletedAtIsNullOrderByUpdatedAtDesc(eq(MINE), any())).thenReturn(List.of(logo, reel));
        lenient().when(versionRepo.findByAssetIdAndVersionNumber(any(), eq(1))).thenReturn(Optional.empty());

        assertThat(s.list(MINE, null, null, null, null, null)).hasSize(2);
        assertThat(s.list(MINE, "reel", null, null, null, null)).extracting("name").containsExactly("Showreel");
        assertThat(s.list(MINE, null, "BRAND", null, null, null)).extracting("name").containsExactly("Logo");
        assertThat(s.list(MINE, null, null, "video", null, null)).extracting("name").containsExactly("Showreel");
        assertThat(s.list(MINE, null, null, null, job, null)).extracting("name").containsExactly("Logo");
    }
}
