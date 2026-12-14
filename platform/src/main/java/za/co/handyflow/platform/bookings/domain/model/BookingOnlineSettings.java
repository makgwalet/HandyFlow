package za.co.handyflow.platform.bookings.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

/** How a business's public booking page behaves. One row per business; no row means off. */
@Entity
@Table(name = "booking_online_settings")
@Getter
@NoArgsConstructor
public class BookingOnlineSettings {

    @Id @Column(name = "tenant_id") UUID tenantId;
    boolean enabled;
    @Column(name = "require_approval")    boolean requireApproval = true;
    @Column(name = "cancel_cutoff_hours") int cancelCutoffHours = 24;
    @Column(name = "intro_text")          String introText;
    @Column(name = "policy_text")         String policyText;
    @Column(name = "updated_at")          Instant updatedAt;

    public static BookingOnlineSettings defaults(UUID tenantId) {
        BookingOnlineSettings s = new BookingOnlineSettings();
        s.tenantId = tenantId;
        s.updatedAt = Instant.now();
        return s;
    }

    public void update(boolean enabled, boolean requireApproval, int cancelCutoffHours, String introText, String policyText) {
        this.enabled = enabled;
        this.requireApproval = requireApproval;
        this.cancelCutoffHours = Math.max(0, Math.min(720, cancelCutoffHours));
        this.introText = introText;
        this.policyText = policyText;
        this.updatedAt = Instant.now();
    }
}
