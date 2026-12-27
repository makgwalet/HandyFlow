package za.co.handyflow.platform.hr.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;
import za.co.handyflow.platform.hr.domain.model.HrEmployee;
import za.co.handyflow.platform.hr.domain.repository.HrEmployeeRepository;
import za.co.handyflow.platform.hr.dto.EmployeeViewResponse;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class EmployeeViewServiceTest {

    private final TenantId tenant = TenantId.of(UUID.randomUUID());
    HrEmployeeRepository repo;
    EmployeeAuditService audit;
    EmployeeViewService service;
    HrEmployee boss, member, outsider;
    final UUID bossLogin = UUID.randomUUID();

    private HrEmployee person(String first, String last) {
        HrEmployee e = HrEmployee.create(tenant, "EMP-" + first, first, last, LocalDate.of(2024, 1, 1), "PERMANENT", new BigDecimal("30000"), "MONTHLY");
        e.setIdNumber("8001015009087");
        e.setBankAccountNumber("62000011112222");
        e.setBankName("FNB");
        return e;
    }

    @BeforeEach
    void setUp() {
        repo = mock(HrEmployeeRepository.class);
        audit = mock(EmployeeAuditService.class);
        service = new EmployeeViewService(repo, audit);
        boss = person("Boss", "Mokoena");
        member = person("Member", "Dlamini");
        outsider = person("Other", "Naidoo");
        boss.setUserId(bossLogin);
        member.setManagerId(boss.getId());
        when(repo.hasDirectReports(any(), eq(bossLogin))).thenReturn(true);
        when(repo.teamOf(any(), eq(bossLogin))).thenReturn(List.of(boss.getId(), member.getId()));
        when(repo.findTeam(any(), eq(Set.of(boss.getId(), member.getId())), any(), any(), any())).thenAnswer(i -> new PageImpl<>(List.of(member, boss), i.getArgument(4), 2));
        when(repo.findNames(any(), eq(Set.of(boss.getId())))).thenReturn(List.<Object[]>of(new Object[]{boss.getId(), "Boss", "Mokoena"}));
        when(repo.findActiveById(any(), eq(boss.getId()))).thenReturn(Optional.of(boss));
        when(repo.findActiveById(any(), eq(member.getId()))).thenReturn(Optional.of(member));
        when(repo.findActiveById(any(), eq(outsider.getId()))).thenReturn(Optional.of(outsider));
    }

    @Test
    void readOnlyHrSeesWorkingDetailsOnly() {
        EmployeeViewResponse v = service.get(tenant, member.getId(), Set.of("HR_READ"), UUID.randomUUID());

        assertThat(v.fullName()).isEqualTo("Member Dlamini");
        assertThat(v.idNumber()).isNull();
        assertThat(v.grossSalary()).isNull();
        assertThat(v.bankAccountMasked()).isNull();
        assertThat(v.canSeeSensitive()).isFalse();
        assertThat(v.canSeeCompensation()).isFalse();
    }

    @Test
    void sensitivePermissionShowsPersonalDataButNotPay() {
        EmployeeViewResponse v = service.get(tenant, member.getId(), Set.of("HR_READ", "HR_SENSITIVE_READ"), UUID.randomUUID());

        assertThat(v.idNumber()).isEqualTo("8001015009087");
        assertThat(v.grossSalary()).isNull();
    }

    @Test
    void compensationPermissionShowsPayWithAMaskedAccount() {
        EmployeeViewResponse v = service.get(tenant, member.getId(), Set.of("HR_READ", "HR_COMPENSATION_READ"), UUID.randomUUID());

        assertThat(v.grossSalary()).isEqualByComparingTo("30000");
        assertThat(v.bankAccountMasked()).isEqualTo("••••2222");
        assertThat(v.idNumber()).isNull();
    }

    @Test
    void lookingAtPersonalDataAndPayIsRecorded() {
        UUID actor = UUID.randomUUID();
        service.get(tenant, member.getId(), Set.of("HR_READ", "HR_SENSITIVE_READ", "HR_COMPENSATION_READ"), actor);

        verify(audit).recordViewOnce(tenant, member.getId(), "VIEWED_PERSONAL_DATA", actor);
        verify(audit).recordViewOnce(tenant, member.getId(), "VIEWED_PAY", actor);
    }

    @Test
    void lookingAtOrdinaryDetailsIsNotRecorded() {
        service.get(tenant, member.getId(), Set.of("HR_READ"), UUID.randomUUID());

        verifyNoInteractions(audit);
    }

    @Test
    void managerSeesTheirOwnTeamWithoutPersonalDataOrPay() {
        EmployeeViewResponse v = service.get(tenant, member.getId(), Set.of("HR_TEAM_READ", "HR_SENSITIVE_READ", "HR_COMPENSATION_READ"), bossLogin);

        assertThat(v.fullName()).isEqualTo("Member Dlamini");
        assertThat(v.idNumber()).isNull();
        assertThat(v.grossSalary()).isNull();
    }

    @Test
    void managerCannotOpenSomeoneOutsideTheirTeam() {
        assertThatThrownBy(() -> service.get(tenant, outsider.getId(), Set.of("HR_TEAM_READ"), bossLogin))
                .isInstanceOf(AccessDeniedException.class);
    }

    /** Audit tab 8: the names on a page and the team of one manager no longer load every employee of the company. */
    @Test
    void neitherAPageNorATeamLoadsTheWholeCompany() {
        when(repo.findAllActive(any(), any(), any(), any())).thenReturn(new PageImpl<>(List.of(member, outsider), PageRequest.of(0, 2), 5_000));

        var page = service.list(tenant, null, null, PageRequest.of(0, 2), Set.of("HR_READ"), UUID.randomUUID());
        service.get(tenant, member.getId(), Set.of("HR_TEAM_READ"), bossLogin);

        assertThat(page.getContent().get(0).managerName()).isEqualTo("Boss Mokoena");
        assertThat(page.getContent().get(1).managerName()).isNull();
        verify(repo, times(1)).findNames(any(), any());
        verify(repo, never()).findNotTerminated(any());
    }

    @Test
    void managerWithoutALinkedEmployeeSeesNobody() {
        var page = service.list(tenant, null, null, PageRequest.of(0, 50), Set.of("HR_TEAM_READ"), UUID.randomUUID());

        assertThat(page.getTotalElements()).isEqualTo(0L);
    }

    @Test
    void managerListHoldsTheirTeamOnly() {
        var page = service.list(tenant, null, null, PageRequest.of(0, 50), Set.of("HR_TEAM_READ"), bossLogin);

        List<String> names = page.getContent().stream().map(EmployeeViewResponse::fullName).toList();
        assertThat(names).contains("Boss Mokoena", "Member Dlamini");
        assertThat(names).doesNotContain("Other Naidoo");
    }

    @Test
    void wideHrPermissionOverridesTeamScope() {
        UUID actor = UUID.randomUUID();
        EmployeeViewResponse v = service.get(tenant, outsider.getId(), Set.of("HR_READ", "HR_TEAM_READ"), actor);

        assertThat(v.fullName()).isEqualTo("Other Naidoo");
    }

    @Test
    void theExpiringListIsForThoseWhoMaySeeIdentityDocumentsOnly() {
        for (Set<String> held : List.of(Set.of("HR_READ"), Set.of("HR_TEAM_READ"), Set.<String>of())) {
            assertThatThrownBy(() -> service.listExpiring(tenant, null, null, 30, LocalDate.of(2026, 10, 28), PageRequest.of(0, 20), held))
                    .isInstanceOf(AccessDeniedException.class);
        }
        verify(repo, never()).findAllActiveExpiring(any(), any(), any(), any(), any());
    }

    @Test
    void theExpiringListRefusesDaysOutsideZeroToAYear() {
        Set<String> held = Set.of("HR_READ", "HR_SENSITIVE_READ");
        assertThatThrownBy(() -> service.listExpiring(tenant, null, null, -1, LocalDate.of(2026, 10, 28), PageRequest.of(0, 20), held)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.listExpiring(tenant, null, null, 367, LocalDate.of(2026, 10, 28), PageRequest.of(0, 20), held)).isInstanceOf(IllegalArgumentException.class);
        verify(repo, never()).findAllActiveExpiring(any(), any(), any(), any(), any());
    }

    @Test
    void theExpiringListAsksForDocumentsEndingByTodayPlusTheDays() {
        member.setWorkPermit("GENERAL_WORK", "W-1", LocalDate.of(2026, 11, 20));
        PageRequest page = PageRequest.of(0, 20);
        when(repo.findAllActiveExpiring(any(), any(), any(), eq(LocalDate.of(2026, 11, 27)), any())).thenReturn(new PageImpl<>(List.of(member), page, 1));

        var out = service.listExpiring(tenant, null, null, 30, LocalDate.of(2026, 10, 28), page, Set.of("HR_READ", "HR_SENSITIVE_READ"));

        assertThat(out.getTotalElements()).isEqualTo(1);
        assertThat(out.getContent().get(0).fullName()).isEqualTo("Member Dlamini");
        verify(repo).findAllActiveExpiring(any(), eq(null), eq(null), eq(LocalDate.of(2026, 11, 27)), eq(page));
    }
}
