package za.co.handyflow.platform.approvals.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.SetupCheck;

import java.util.UUID;

/** The step "Set approval rules" of the setup checklist. */
@Component
@RequiredArgsConstructor
class ApprovalRulesSetupCheck implements SetupCheck {

    private final JdbcTemplate jdbc;

    @Override public String step() { return "APPROVAL_RULES"; }

    @Override public boolean done(UUID tenantId) { return Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM approval_rules WHERE tenant_id = ?)", Boolean.class, tenantId)); }
}
