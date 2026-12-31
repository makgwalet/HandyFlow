package za.co.handyflow.platform.hr.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import za.co.handyflow.platform.hr.domain.model.HrEmployee;
import za.co.handyflow.platform.hr.domain.model.HrEmployeePortalAccessGrant;
import za.co.handyflow.platform.hr.domain.repository.HrEmployeePortalAccessGrantRepository;
import za.co.handyflow.platform.hr.domain.repository.HrEmployeeRepository;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.PortalJwtService;
import za.co.handyflow.platform.shared.PortalUserRepository;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class HrEmployeePortalAuthServiceTest {

    private final HrEmployeePortalAccessGrantRepository grants = mock(HrEmployeePortalAccessGrantRepository.class);
    private final HrEmployeeRepository employees = mock(HrEmployeeRepository.class);
    private final EmailService email = mock(EmailService.class);
    private final LetterContext letters = mock(LetterContext.class);
    private final HrEmployeePortalAuthService service = new HrEmployeePortalAuthService(mock(PortalUserRepository.class), grants, employees,
            mock(PasswordEncoder.class), mock(PortalJwtService.class), email, letters);

    private final TenantId tenant = TenantId.of(UUID.randomUUID());
    private final UUID employee = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "frontendUrl", "https://app.test");
        HrEmployee e = mock(HrEmployee.class);
        when(e.getFirstName()).thenReturn("Thandi");
        when(e.getEmail()).thenReturn("thandi@example.com");
        when(employees.findActiveById(tenant, employee)).thenReturn(Optional.of(e));
        when(letters.companyName(tenant)).thenReturn("Zeta & Sons");
    }

    private HrEmployeePortalAccessGrant earlier() {
        return HrEmployeePortalAccessGrant.createInvite(tenant.getValue(), employee, "thandi@example.com", null);
    }

    @Test
    @DisplayName("The invitation names the company and leads to a page that exists; a waiting one stops working")
    void invite() {
        HrEmployeePortalAccessGrant waiting = earlier();
        when(grants.findByTenantAndEmployee(tenant.getValue(), employee)).thenReturn(List.of(waiting));
        service.createInvite(tenant, employee, null, UUID.randomUUID());
        assertThat(waiting.isInviteValid()).isFalse();
        ArgumentCaptor<String> html = ArgumentCaptor.forClass(String.class);
        verify(email).send(eq("thandi@example.com"), contains("Zeta"), html.capture());
        assertThat(html.getValue()).contains("https://app.test/hr-portal/register?token=").contains("Zeta &amp; Sons");
    }

    @Test
    @DisplayName("Somebody who already uses the portal is not invited again: two live accesses to one record would break every page")
    void alreadyIn() {
        HrEmployeePortalAccessGrant live = earlier();
        live.acceptInvite(UUID.randomUUID());
        when(grants.findByTenantAndEmployee(tenant.getValue(), employee)).thenReturn(List.of(live));
        assertThatThrownBy(() -> service.createInvite(tenant, employee, null, null))
                .isInstanceOfSatisfying(HandyFlowException.class, e -> assertThat(e.getErrorCode()).isEqualTo("ALREADY_ACTIVE"));
        assertThat(live.getStatus()).isEqualTo("ACTIVE");
        verify(email, never()).send(any(), any(), any());
    }
}
