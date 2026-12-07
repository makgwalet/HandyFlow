package za.co.handyflow.platform.fuel.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.fuel.application.internal.FuelSignatureStore.PodSignatureRules;
import za.co.handyflow.platform.fuel.domain.repository.FuelDeliveryEvidenceRepository;
import za.co.handyflow.platform.shared.FileStorageService;
import za.co.handyflow.platform.shared.TenantId;

import java.util.Base64;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

/** Fuel audit P0-1 (signature too long for its column) and P0-3 (receipt PDF fetched URLs). */
class FuelSignatureStoreTest {

    static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 13};
    static final String PNG_URI = "data:image/png;base64," + Base64.getEncoder().encodeToString(PNG);

    @Test
    void acceptsAPngDataUriAndChecksTheRealType() {
        var d = PodSignatureRules.decode(PNG_URI, 1024);
        assertThat(d.contentType()).isEqualTo("image/png");
        assertThat(d.bytes()).isEqualTo(PNG);
    }

    @Test
    void refusesUrlsSoTheServerNeverFetchesThem() {
        assertThatThrownBy(() -> PodSignatureRules.decode("http://169.254.169.254/latest/meta-data", 1024))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PodSignatureRules.decode("file:///etc/passwd", 1024))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void refusesAnImageLabelOnSomethingThatIsNotAnImage() {
        String fake = "data:image/png;base64," + Base64.getEncoder().encodeToString("<svg onload=x>".getBytes());
        assertThatThrownBy(() -> PodSignatureRules.decode(fake, 1024)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PodSignatureRules.decode("data:image/png,notbase64", 1024)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void refusesAnOversizedImage() {
        byte[] big = new byte[3000];
        System.arraycopy(PNG, 0, big, 0, PNG.length);
        String uri = "data:image/png;base64," + Base64.getEncoder().encodeToString(big);
        assertThatThrownBy(() -> PodSignatureRules.decode(uri, 1024)).hasMessageContaining("too large");
    }

    @Test
    void readNeverOpensAUrl() {
        var storage = mock(FileStorageService.class);
        var repo = mock(FuelDeliveryEvidenceRepository.class);
        var store = new FuelSignatureStore(repo, storage);
        TenantId t = TenantId.of(UUID.randomUUID());
        assertThat(store.read(t, "http://169.254.169.254/latest/meta-data")).isEmpty();
        assertThat(store.read(t, "https://example.com/sig.png")).isEmpty();
        verifyNoInteractions(storage, repo);
    }

    @Test
    void readStillShowsAnOldInlineSignature() {
        var store = new FuelSignatureStore(mock(FuelDeliveryEvidenceRepository.class), mock(FileStorageService.class));
        assertThat(store.read(TenantId.of(UUID.randomUUID()), PNG_URI)).contains(PNG);
    }

    @Test
    void storedReferenceFitsTheOldColumn() {
        assertThat((FuelSignatureStore.REF_PREFIX + UUID.randomUUID()).length()).isLessThan(500);
    }
}
