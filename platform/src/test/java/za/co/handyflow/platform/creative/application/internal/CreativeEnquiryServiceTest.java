package za.co.handyflow.platform.creative.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.creative.domain.model.CreEnquiry;
import za.co.handyflow.platform.creative.domain.model.CreJob;
import za.co.handyflow.platform.creative.domain.repository.CreEnquiryRepository;
import za.co.handyflow.platform.creative.domain.repository.CreJobRepository;
import za.co.handyflow.platform.creative.dto.EnquiryRequest;
import za.co.handyflow.platform.crm.CrmFacade;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CreativeEnquiryServiceTest {

    @Mock private CreEnquiryRepository enquiryRepo;
    @Mock private CreJobRepository jobRepo;
    @Mock private AuditTrailFacade auditTrail;
    @Mock private CrmFacade crm;

    private static final TenantId MINE = TenantId.of(UUID.randomUUID());

    private CreativeEnquiryService service() {
        CreativeEnquiryService s = new CreativeEnquiryService(enquiryRepo, jobRepo, auditTrail);
        ReflectionTestUtils.setField(s, "crm", crm);
        return s;
    }

    private static EnquiryRequest req(UUID customerId, String jobType) {
        return new EnquiryRequest(customerId, "Thandi", "thandi@example.com", null, "New logo", jobType, "We need a logo", "WEB");
    }

    private CreEnquiry stored(String status) {
        CreEnquiry e = CreEnquiry.create(MINE, null, "Thandi", "t@example.com", null, "New logo", "LOGO", "msg", null, UUID.randomUUID());
        if ("LOST".equals(status)) e.markLost("too dear");
        if ("CONVERTED".equals(status)) e.markConverted(UUID.randomUUID());
        when(enquiryRepo.findActive(e.getId(), MINE)).thenReturn(Optional.of(e));
        return e;
    }

    @Test @DisplayName("an enquiry is saved as NEW and recorded")
    void create() {
        var res = service().create(MINE, UUID.randomUUID(), req(null, "LOGO"));
        assertThat(res.status()).isEqualTo("NEW");
        verify(enquiryRepo).save(any());
        verify(auditTrail).record(org.mockito.ArgumentMatchers.eq(MINE), org.mockito.ArgumentMatchers.eq("CREATIVE_ENQUIRY_CREATED"), any(), any(), any(), any());
    }

    @Test @DisplayName("an unknown job type or a customer from elsewhere is refused with a 400")
    void createRefusals() {
        assertThatThrownBy(() -> service().create(MINE, null, req(null, "SPACESHIP")))
                .isInstanceOfSatisfying(HandyFlowException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
        UUID stranger = UUID.randomUUID();
        when(crm.customerExists(MINE, stranger)).thenReturn(false);
        assertThatThrownBy(() -> service().create(MINE, null, req(stranger, "LOGO")))
                .isInstanceOfSatisfying(HandyFlowException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
        verify(enquiryRepo, never()).save(any());
    }

    @Test @DisplayName("converting creates a job in BRIEFING from the enquiry and marks the enquiry converted")
    void convert() {
        CreEnquiry e = stored("NEW");
        UUID user = UUID.randomUUID();

        var res = service().convert(MINE, e.getId(), user);

        ArgumentCaptor<CreJob> job = ArgumentCaptor.forClass(CreJob.class);
        verify(jobRepo).save(job.capture());
        assertThat(job.getValue().getTitle()).isEqualTo("New logo");
        assertThat(job.getValue().getClientName()).isEqualTo("Thandi");
        assertThat(job.getValue().getDescription()).isEqualTo("msg");
        assertThat(job.getValue().getStatus()).isEqualTo("BRIEFING");
        assertThat(res.status()).isEqualTo("CONVERTED");
        assertThat(res.jobId()).isEqualTo(job.getValue().getId());
    }

    @Test @DisplayName("an enquiry that is already converted or lost cannot be converted, edited or marked lost")
    void conflicts() {
        CreEnquiry done = stored("CONVERTED");
        CreEnquiry lost = stored("LOST");
        for (UUID id : new UUID[]{done.getId(), lost.getId()}) {
            assertThatThrownBy(() -> service().convert(MINE, id, null)).isInstanceOf(HandyFlowException.class);
            assertThatThrownBy(() -> service().update(MINE, id, req(null, "LOGO"))).isInstanceOf(HandyFlowException.class);
            assertThatThrownBy(() -> service().markLost(MINE, id, "x")).isInstanceOf(HandyFlowException.class);
        }
        verify(jobRepo, never()).save(any());
    }

    @Test @DisplayName("a lost enquiry can be reopened; a new one cannot")
    void reopen() {
        CreEnquiry lost = stored("LOST");
        CreEnquiry fresh = stored("NEW");
        assertThat(service().reopen(MINE, lost.getId()).status()).isEqualTo("NEW");
        assertThatThrownBy(() -> service().reopen(MINE, fresh.getId())).isInstanceOf(HandyFlowException.class);
    }

    @Test @DisplayName("another tenant's enquiry, or one that does not exist, is not found")
    void notFound() {
        UUID id = UUID.randomUUID();
        when(enquiryRepo.findActive(id, MINE)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service().get(MINE, id)).isInstanceOf(ResourceNotFoundException.class);
    }
}
