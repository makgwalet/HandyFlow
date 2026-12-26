package za.co.handyflow.platform.admin.application.internal;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import za.co.handyflow.platform.admin.domain.model.AdminUser;
import za.co.handyflow.platform.admin.domain.repository.AdminAuditLogRepository;
import za.co.handyflow.platform.admin.domain.repository.AdminUserRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class AdminBootstrapTest {

    final AdminUserRepository users = mock(AdminUserRepository.class);

    private void start(String email, String password) {
        new AdminBootstrap(users, mock(AdminAuditLogRepository.class), new BCryptPasswordEncoder(4), mock(JdbcTemplate.class), email, password, "").run(null);
    }

    @Test void createsAnOwnerWhoMustChangeThePasswordAndHasNoTwoFactorYet() {
        start(" Owner@HandyFlow.co.za ", "seven yellow bakkies");
        ArgumentCaptor<AdminUser> made = ArgumentCaptor.forClass(AdminUser.class);
        verify(users).saveAndFlush(made.capture());
        assertThat(made.getValue().getEmail()).isEqualTo("owner@handyflow.co.za");
        assertThat(made.getValue().getRole()).isEqualTo("SUPERADMIN");
        assertThat(made.getValue().isMustChangePassword()).isTrue();
        assertThat(made.getValue().isTotpEnabled()).isFalse();
    }

    @Test void doesNothingWhenAnActiveAdminExists() {
        when(users.existsByActiveTrue()).thenReturn(true);
        start("owner@handyflow.co.za", "seven yellow bakkies");
        verify(users, never()).saveAndFlush(any());
    }

    @Test void doesNothingWhenUnsetWeakOrTheAddressBelongsToADisabledAdmin() {
        start("", "");
        start("owner@handyflow.co.za", "short");
        start("not-an-address", "seven yellow bakkies");
        when(users.existsByEmail("superadmin@handyflow.co.za")).thenReturn(true);
        start("superadmin@handyflow.co.za", "seven yellow bakkies");
        verify(users, never()).saveAndFlush(any());
    }
}
