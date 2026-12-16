package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.dao.DataIntegrityViolationException;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.pos.domain.model.PosTill;
import za.co.handyflow.platform.pos.domain.repository.PosCashSessionRepository;
import za.co.handyflow.platform.pos.domain.repository.PosTillRepository;
import za.co.handyflow.platform.pos.dto.CreateTillRequest;
import za.co.handyflow.platform.pos.dto.UpdateTillRequest;
import za.co.handyflow.platform.shared.BusinessException;
import za.co.handyflow.platform.shared.NotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PosTillServiceTest {

    @Mock PosTillRepository tillRepo;
    @Mock PosCashSessionRepository sessionRepo;
    @Mock PosSettingsService settings;
    @Mock AuditTrailFacade trail;
    @InjectMocks PosTillService service;

    private final TenantId tenant = TenantId.generate();
    private final UUID user = UUID.randomUUID();

    @BeforeEach void setUp() {
        when(tillRepo.saveAndFlush(any(PosTill.class))).thenAnswer(i -> i.getArgument(0));
    }

    @Test void createStoresAnUpperCasedCodeAndAuditsIt() {
        var r = service.create(tenant, new CreateTillRequest("front-1", " Front counter "));
        assertThat(r.code()).isEqualTo("FRONT-1");
        assertThat(r.name()).isEqualTo("Front counter");
        assertThat(r.active()).isTrue();
        verify(trail).record(eq(tenant), eq("POS_TILL_CREATED"), eq("POS_TILL"), any(), any(), any());
    }

    @Test void createRefusesBadInputAndDuplicates() {
        assertThatThrownBy(() -> service.create(tenant, new CreateTillRequest("bad code", "x"))).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.create(tenant, new CreateTillRequest("T1", " "))).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.create(tenant, null)).isInstanceOf(BusinessException.class);
        when(tillRepo.codeExists(tenant, "T1")).thenReturn(true);
        assertThatThrownBy(() -> service.create(tenant, new CreateTillRequest("t1", "Again"))).hasMessageContaining("already exists");
        verify(tillRepo, never()).saveAndFlush(any());
    }

    @Test void aRaceOnTheUniqueIndexIsReportedAsDuplicate() {
        when(tillRepo.saveAndFlush(any(PosTill.class))).thenThrow(new DataIntegrityViolationException("dup"));
        assertThatThrownBy(() -> service.create(tenant, new CreateTillRequest("T1", "One"))).hasMessageContaining("already exists");
    }

    @Test void aTillOfAnotherTenantIsNotFound() {
        UUID id = UUID.randomUUID();
        when(tillRepo.findByIdAndTenantId(id, tenant)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.update(tenant, id, new UpdateTillRequest("x", null))).isInstanceOf(NotFoundException.class);
    }

    @Test void aTillWithAnOpenSessionCannotBeRetired() {
        PosTill till = PosTill.create(tenant, "T1", "One");
        when(tillRepo.findByIdAndTenantId(till.getId(), tenant)).thenReturn(Optional.of(till));
        when(sessionRepo.hasOpenSessionOnTill(tenant, till.getId())).thenReturn(true);
        assertThatThrownBy(() -> service.update(tenant, till.getId(), new UpdateTillRequest(null, false)))
                .hasMessageContaining("open cash session");
        assertThat(till.isActive()).isTrue();
    }

    @Test void theLastActiveTillCannotBeRetiredWhileSeveralTillsAreOn() {
        PosTill till = PosTill.create(tenant, "T1", "One");
        when(tillRepo.findByIdAndTenantId(till.getId(), tenant)).thenReturn(Optional.of(till));
        when(settings.multiTill(tenant)).thenReturn(true);
        when(tillRepo.countActive(tenant)).thenReturn(1L);
        assertThatThrownBy(() -> service.update(tenant, till.getId(), new UpdateTillRequest(null, false)))
                .hasMessageContaining("at least one active till");
    }

    @Test void renameAndRetireWork() {
        PosTill till = PosTill.create(tenant, "T1", "One");
        when(tillRepo.findByIdAndTenantId(till.getId(), tenant)).thenReturn(Optional.of(till));
        var r = service.update(tenant, till.getId(), new UpdateTillRequest(" Back office ", false));
        assertThat(r.name()).isEqualTo("Back office");
        assertThat(r.active()).isFalse();
        verify(trail).record(eq(tenant), eq("POS_TILL_UPDATED"), eq("POS_TILL"), eq(till.getId()), any(), any());
    }

    @Test void multiTillOnNeedsNoOpenSessionAndAnActiveTill() {
        when(settings.multiTill(tenant)).thenReturn(false);
        when(sessionRepo.countOpen(tenant)).thenReturn(1L);
        when(tillRepo.countActive(tenant)).thenReturn(1L);
        assertThatThrownBy(() -> service.setMultiTill(tenant, true, user)).hasMessageContaining("Close the open cash session");
        when(sessionRepo.countOpen(tenant)).thenReturn(0L);
        when(tillRepo.countActive(tenant)).thenReturn(0L);
        assertThatThrownBy(() -> service.setMultiTill(tenant, true, user)).hasMessageContaining("at least one till");
        verify(settings, never()).setMultiTill(any(), org.mockito.ArgumentMatchers.anyBoolean());

        when(tillRepo.countActive(tenant)).thenReturn(2L);
        assertThat(service.setMultiTill(tenant, true, user)).isTrue();
        verify(settings).setMultiTill(tenant, true);
        verify(trail).record(eq(tenant), eq("POS_MULTI_TILL_CHANGED"), anyString(), any(), any(), any());
    }

    @Test void multiTillOffIsRefusedWhileATillSessionIsOpenAndANoOpChangeWritesNothing() {
        when(settings.multiTill(tenant)).thenReturn(true);
        when(sessionRepo.hasOpenTillSession(tenant)).thenReturn(true);
        assertThatThrownBy(() -> service.setMultiTill(tenant, false, user)).isInstanceOf(BusinessException.class);
        assertThat(service.setMultiTill(tenant, true, user)).isTrue();
        verify(settings, never()).setMultiTill(any(), org.mockito.ArgumentMatchers.anyBoolean());
        verify(trail, never()).record(any(), anyString(), anyString(), any(), any(), any());
    }
}
