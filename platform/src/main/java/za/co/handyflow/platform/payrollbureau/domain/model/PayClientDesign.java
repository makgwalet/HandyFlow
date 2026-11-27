package za.co.handyflow.platform.payrollbureau.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.payrollbureau.domain.rules.DesignRules;
import za.co.handyflow.platform.payrollbureau.domain.rules.DesignRules.Design;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "pay_client_designs")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PayClientDesign {
    @Id private UUID id = UUID.randomUUID();
    @Column(name = "tenant_id", nullable = false) private UUID tenantId;
    @Column(name = "pay_client_id", nullable = false) private UUID payClientId;
    @Column(name = "accent", nullable = false) private String accent = DesignRules.DEFAULT_ACCENT;
    @Column(name = "paper", nullable = false) private String paper = DesignRules.A4;
    @Column(name = "font_size", nullable = false) private String fontSize = DesignRules.NORMAL;
    @Column(name = "footer") private String footer;
    @Column(name = "employer_contributions", nullable = false) private boolean employerContributions = true;
    @Column(name = "leave_balances", nullable = false) private boolean leaveBalances;
    @Column(name = "tax_references", nullable = false) private boolean taxReferences = true;
    @Column(name = "bank_details", nullable = false) private boolean bankDetails;
    @Column(name = "updated_by") private UUID updatedBy;
    @Column(name = "updated_at", nullable = false) private Instant updatedAt = Instant.now();
    @Version private Long version;

    public static PayClientDesign create(UUID tenantId, UUID clientId) {
        PayClientDesign d = new PayClientDesign();
        d.tenantId = tenantId; d.payClientId = clientId;
        return d;
    }

    public void apply(Design d, UUID by) {
        accent = d.accent().toUpperCase(); paper = d.paper(); fontSize = d.fontSize(); footer = DesignRules.cleanFooter(d.footer());
        employerContributions = d.employerContributions(); leaveBalances = d.leaveBalances(); taxReferences = d.taxReferences(); bankDetails = d.bankDetails();
        updatedBy = by; updatedAt = Instant.now();
    }

    public Design toDesign() { return new Design(accent, paper, fontSize, footer, employerContributions, leaveBalances, taxReferences, bankDetails); }
}
