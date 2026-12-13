package za.co.handyflow.platform.projects.application.internal;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import za.co.handyflow.platform.projects.application.internal.document.PmLetterhead;
import za.co.handyflow.platform.projects.domain.model.Project;
import za.co.handyflow.platform.projects.domain.model.SiteDiary;
import za.co.handyflow.platform.projects.domain.repository.*;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.document.DocumentRenderer;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

/** A member of project A must not be able to print project B's diary through A's URL. */
@ExtendWith(MockitoExtension.class)
class PmPdfServiceScopeTest {

    @Mock ProjectRepository projectRepo;
    @Mock ProjectRiskRepository riskRepo;
    @Mock SiteDiaryRepository siteDiaryRepo;
    @Mock SnagItemRepository snagItemRepo;
    @Mock ChangeOrderRepository coRepo;
    @Mock ChangeOrderCostLineRepository coLineRepo;
    @Mock ChangeOrderTaskRepository coTaskRepo;
    @Mock ChangeOrderRevisionRepository coRevisionRepo;
    @Mock ProjectTaskRepository taskRepo;
    @Mock PmLetterhead letterhead;
    @Mock DocumentRenderer renderer;

    UUID tenant = UUID.randomUUID(), projectA = UUID.randomUUID(), projectB = UUID.randomUUID(), diaryOfB = UUID.randomUUID();

    @BeforeEach void ctx() { TenantContext.setTenantId(tenant.toString()); }
    @AfterEach void clear() { TenantContext.clear(); }

    @Test
    void aDiaryThatBelongsToAnotherProjectIsNotFoundThroughThisProjectsUrl() {
        when(projectRepo.findByTenantAndId(tenant, projectA)).thenReturn(Optional.of(mock(Project.class)));
        SiteDiary diary = mock(SiteDiary.class);
        when(diary.getProjectId()).thenReturn(projectB);
        when(siteDiaryRepo.findByTenantAndId(tenant, diaryOfB)).thenReturn(Optional.of(diary));

        PmPdfService pdf = new PmPdfService(projectRepo, riskRepo, siteDiaryRepo, snagItemRepo, coRepo,
                coLineRepo, coTaskRepo, coRevisionRepo, taskRepo, letterhead, renderer);
        assertThrows(HandyFlowException.class, () -> pdf.generateSiteDiary(projectA, diaryOfB));
        verifyNoInteractions(renderer);
    }
}
