package za.co.handyflow.platform.recruitmentagency.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.recruitmentagency.dto.CvDownload;
import za.co.handyflow.platform.shared.TenantId;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RecruitmentAgencyCvReadServiceTest {

    private final TenantId tenant = TenantId.of(UUID.randomUUID());
    private final UUID candidate = UUID.randomUUID();
    private final UUID user = UUID.randomUUID();
    private final RecruitmentAgencyService agency = mock(RecruitmentAgencyService.class);
    private final RecruitmentAgencyCvTextExtractor extractor = mock(RecruitmentAgencyCvTextExtractor.class);
    private final RecruitmentAgencyCvReadService service = new RecruitmentAgencyCvReadService(agency, extractor);

    private void cv(String text) {
        when(agency.downloadCv(tenant, candidate, user, "Rec")).thenReturn(new CvDownload(new byte[]{1}, "cv.pdf", "application/pdf"));
        when(extractor.extract(any(), any(), any())).thenReturn(text);
    }

    @Test
    void suggestsFromTheCvText() {
        cv("Thabo Mokoena\nthabo@example.com\nJohannesburg\n");
        var r = service.suggestions(tenant, candidate, user, "Rec");
        assertThat(r.fullName()).isEqualTo("Thabo Mokoena");
        assertThat(r.email()).isEqualTo("thabo@example.com");
        assertThat(r.note()).isNull();
    }

    @Test
    void anUnreadableCvGivesANoteNotAnError() {
        cv(null);
        var r = service.suggestions(tenant, candidate, user, "Rec");
        assertThat(r.note()).contains("could not be read");
        assertThat(r.skills()).isEmpty();
    }

    @Test
    void aCvWithNothingUsefulSaysSo() {
        cv("12345 !!!");
        assertThat(service.suggestions(tenant, candidate, user, "Rec").note()).contains("Nothing could be picked out");
    }
}
