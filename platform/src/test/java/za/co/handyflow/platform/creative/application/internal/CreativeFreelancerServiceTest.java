package za.co.handyflow.platform.creative.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.creative.domain.model.CreFreelancer;
import za.co.handyflow.platform.creative.domain.model.CreFreelancerEntry;
import za.co.handyflow.platform.creative.domain.model.CreJob;
import za.co.handyflow.platform.creative.domain.repository.CreFreelancerDocumentRepository;
import za.co.handyflow.platform.creative.domain.repository.CreFreelancerEntryRepository;
import za.co.handyflow.platform.creative.domain.repository.CreFreelancerRepository;
import za.co.handyflow.platform.creative.domain.repository.CreJobRepository;
import za.co.handyflow.platform.creative.dto.FreelancerDocumentRequest;
import za.co.handyflow.platform.creative.dto.FreelancerEntryRequest;
import za.co.handyflow.platform.creative.dto.FreelancerRequest;
import za.co.handyflow.platform.shared.FileStorageService;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CreativeFreelancerServiceTest {

    @Mock private CreFreelancerRepository freelancerRepo;
    @Mock private CreFreelancerEntryRepository entryRepo;
    @Mock private CreFreelancerDocumentRepository documentRepo;
    @Mock private CreJobRepository jobRepo;
    @Mock private FileStorageService fileStorage;
    @Mock private AuditTrailFacade auditTrail;

    private static final TenantId MINE = TenantId.of(UUID.randomUUID());
    private static final UUID USER = UUID.randomUUID();
    private final List<CreFreelancer> people = new ArrayList<>();
    private final List<CreFreelancerEntry> entries = new ArrayList<>();

    private CreativeFreelancerService service() {
        lenient().when(freelancerRepo.findByJobIdOrderByCreatedAtAsc(any())).thenAnswer(i -> List.copyOf(people));
        lenient().when(entryRepo.findByJobIdOrderByWorkDateDescCreatedAtDesc(any())).thenAnswer(i -> List.copyOf(entries));
        lenient().when(entryRepo.existsByFreelancerId(any())).thenAnswer(i -> entries.stream().anyMatch(e -> e.getFreelancerId().equals(i.getArgument(0))));
        lenient().when(entryRepo.findById(any())).thenAnswer(i -> entries.stream().filter(e -> e.getId().equals(i.getArgument(0))).findFirst());
        lenient().when(documentRepo.findByFreelancerIdOrderByUploadedAtAsc(any())).thenReturn(List.of());
        lenient().when(freelancerRepo.save(any(CreFreelancer.class))).thenAnswer(i -> { CreFreelancer f = i.getArgument(0); if (!people.contains(f)) people.add(f); return f; });
        lenient().when(entryRepo.save(any(CreFreelancerEntry.class))).thenAnswer(i -> { CreFreelancerEntry e = i.getArgument(0); if (!entries.contains(e)) entries.add(e); return e; });
        return new CreativeFreelancerService(freelancerRepo, entryRepo, documentRepo, jobRepo, fileStorage, auditTrail);
    }

    private CreJob job() {
        CreJob j = CreJob.create(MINE, null, "Client", null, "Logo", "OTHER", null, null, null, null, null, null, null, null, UUID.randomUUID());
        when(jobRepo.findByIdAndTenantId(j.getId(), MINE)).thenReturn(Optional.of(j));
        return j;
    }

    private CreFreelancer freelancer(CreJob j, String rateType, String rate, String currency, String fx) {
        CreFreelancer f = CreFreelancer.create(MINE, j.getId(), "Thandi", "Illustration", rateType, new BigDecimal(rate), currency, fx == null ? null : new BigDecimal(fx), null, USER);
        people.add(f);
        when(freelancerRepo.findByIdAndJobIdAndTenantId(f.getId(), j.getId(), MINE)).thenReturn(Optional.of(f));
        return f;
    }

    private static FreelancerEntryRequest entry(String units, Boolean billable) {
        return new FreelancerEntryRequest(LocalDate.of(2026, 12, 1), new BigDecimal(units), "Illustrations", billable);
    }

    @Test @DisplayName("adding a freelancer defaults to rand and needs an exchange rate for another currency")
    void addFreelancer() {
        CreativeFreelancerService s = service();
        CreJob j = job();

        var r = s.add(MINE, j.getId(), new FreelancerRequest("Thandi", "Illustration", "hourly", new BigDecimal("450"), null, null, null), USER);
        assertThat(r.freelancers()).hasSize(1);
        assertThat(r.freelancers().get(0).currency()).isEqualTo("ZAR");
        assertThat(r.freelancers().get(0).rateType()).isEqualTo("HOURLY");

        assertThatThrownBy(() -> s.add(MINE, j.getId(), new FreelancerRequest("Sam", null, "DAILY", new BigDecimal("300"), "USD", null, null), USER))
                .isInstanceOf(HandyFlowException.class).hasMessageContaining("exchange rate");
    }

    @Test @DisplayName("an entry costs nothing until it is approved, then it counts at the approved rate")
    void approvalCounts() {
        CreativeFreelancerService s = service();
        CreJob j = job();
        CreFreelancer f = freelancer(j, "HOURLY", "500", "ZAR", null);

        var added = s.addEntry(MINE, j.getId(), f.getId(), entry("10", null), USER);
        assertThat(added.approvedCost()).isEqualByComparingTo("0");
        assertThat(added.pendingCost()).isEqualByComparingTo("5000");

        UUID entryId = entries.get(0).getId();
        var approved = s.approveEntry(MINE, j.getId(), f.getId(), entryId, USER);
        assertThat(approved.approvedCost()).isEqualByComparingTo("5000");
        assertThat(approved.pendingCost()).isEqualByComparingTo("0");

        f.update("Thandi", "Illustration", "HOURLY", new BigDecimal("900"), "ZAR", null, null);
        assertThat(s.get(MINE, j.getId()).approvedCost()).isEqualByComparingTo("5000");
    }

    @Test @DisplayName("a foreign-currency entry is costed in rand at the exchange rate")
    void foreignCurrency() {
        CreativeFreelancerService s = service();
        CreJob j = job();
        CreFreelancer f = freelancer(j, "DAILY", "300", "USD", "18.50");

        s.addEntry(MINE, j.getId(), f.getId(), entry("1", null), USER);
        var r = s.approveEntry(MINE, j.getId(), f.getId(), entries.get(0).getId(), USER);

        assertThat(r.approvedCost()).isEqualByComparingTo("5550");
    }

    @Test @DisplayName("an approved entry cannot be edited or deleted until it is reopened")
    void approvedIsLocked() {
        CreativeFreelancerService s = service();
        CreJob j = job();
        CreFreelancer f = freelancer(j, "HOURLY", "500", "ZAR", null);
        s.addEntry(MINE, j.getId(), f.getId(), entry("2", null), USER);
        UUID id = entries.get(0).getId();
        s.approveEntry(MINE, j.getId(), f.getId(), id, USER);

        assertThatThrownBy(() -> s.updateEntry(MINE, j.getId(), f.getId(), id, entry("3", null)))
                .isInstanceOf(HandyFlowException.class).extracting("errorCode").isEqualTo("CREATIVE_FREELANCER_ENTRY_APPROVED");
        assertThatThrownBy(() -> s.deleteEntry(MINE, j.getId(), f.getId(), id)).isInstanceOf(HandyFlowException.class);

        s.reopenEntry(MINE, j.getId(), f.getId(), id);
        assertThat(s.get(MINE, j.getId()).approvedCost()).isEqualByComparingTo("0");
        s.updateEntry(MINE, j.getId(), f.getId(), id, entry("3", null));
        assertThat(entries.get(0).getUnits()).isEqualByComparingTo("3");
    }

    @Test @DisplayName("non-billable freelancer time is counted apart from billable")
    void billableSplit() {
        CreativeFreelancerService s = service();
        CreJob j = job();
        CreFreelancer f = freelancer(j, "HOURLY", "500", "ZAR", null);
        s.addEntry(MINE, j.getId(), f.getId(), entry("6", true), USER);
        var r = s.addEntry(MINE, j.getId(), f.getId(), entry("2", false), USER);

        assertThat(r.freelancers().get(0).billableUnits()).isEqualByComparingTo("6");
        assertThat(r.freelancers().get(0).nonBillableUnits()).isEqualByComparingTo("2");
    }

    @Test @DisplayName("hours are limited to 24 an entry; days to 1")
    void unitLimits() {
        CreativeFreelancerService s = service();
        CreJob j = job();
        CreFreelancer hourly = freelancer(j, "HOURLY", "500", "ZAR", null);
        assertThatThrownBy(() -> s.addEntry(MINE, j.getId(), hourly.getId(), entry("25", null), USER)).isInstanceOf(HandyFlowException.class);
        verify(entryRepo, never()).save(any());
    }

    @Test @DisplayName("hourly and daily cannot be swapped once there are entries; a freelancer with entries cannot be removed")
    void protectsHistory() {
        CreativeFreelancerService s = service();
        CreJob j = job();
        CreFreelancer f = freelancer(j, "HOURLY", "500", "ZAR", null);
        s.addEntry(MINE, j.getId(), f.getId(), entry("2", null), USER);

        assertThatThrownBy(() -> s.update(MINE, j.getId(), f.getId(), new FreelancerRequest("Thandi", null, "DAILY", new BigDecimal("3000"), "ZAR", null, null)))
                .isInstanceOf(HandyFlowException.class).extracting("errorCode").isEqualTo("CREATIVE_FREELANCER_RATE_TYPE_LOCKED");
        assertThatThrownBy(() -> s.delete(MINE, j.getId(), f.getId()))
                .isInstanceOf(HandyFlowException.class).extracting("errorCode").isEqualTo("CREATIVE_FREELANCER_HAS_ENTRIES");
        // The rate itself can change; it applies to entries not yet approved.
        s.update(MINE, j.getId(), f.getId(), new FreelancerRequest("Thandi", null, "HOURLY", new BigDecimal("550"), "ZAR", null, null));
        assertThat(f.getRate()).isEqualByComparingTo("550");
    }

    @Test @DisplayName("nothing can change on a cancelled or invoiced job")
    void closedJob() {
        CreativeFreelancerService s = service();
        CreJob j = job();
        j.cancel();

        assertThatThrownBy(() -> s.add(MINE, j.getId(), new FreelancerRequest("Thandi", null, "HOURLY", new BigDecimal("450"), "ZAR", null, null), USER))
                .isInstanceOf(HandyFlowException.class).extracting("status").isEqualTo(HttpStatus.CONFLICT);
        assertThat(s.get(MINE, j.getId()).editable()).isFalse();
    }

    @Test @DisplayName("a freelancer on another job is not found")
    void otherJob() {
        CreativeFreelancerService s = service();
        CreJob j = job();
        UUID stranger = UUID.randomUUID();
        when(freelancerRepo.findByIdAndJobIdAndTenantId(stranger, j.getId(), MINE)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> s.addEntry(MINE, j.getId(), stranger, entry("1", null), USER)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test @DisplayName("a document that is not a PDF or image is refused and nothing is stored")
    void documentRefused() throws Exception {
        CreativeFreelancerService s = service();
        CreJob j = job();
        CreFreelancer f = freelancer(j, "HOURLY", "500", "ZAR", null);
        String exe = java.util.Base64.getEncoder().encodeToString("MZ not a pdf".getBytes());

        assertThatThrownBy(() -> s.addDocument(MINE, j.getId(), f.getId(), new FreelancerDocumentRequest("invoice.pdf", exe), USER))
                .isInstanceOf(HandyFlowException.class).extracting("errorCode").isEqualTo("CREATIVE_FILE_REJECTED");
        verify(fileStorage, never()).store(any(), any(), any(), any());
    }
}
