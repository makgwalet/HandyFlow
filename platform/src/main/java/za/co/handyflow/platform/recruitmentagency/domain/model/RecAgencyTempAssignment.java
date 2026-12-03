package za.co.handyflow.platform.recruitmentagency.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** A temp working for a client at an hourly pay rate and bill rate. */
@Entity
@Table(name = "reca_temp_assignments")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RecAgencyTempAssignment {

    @Id
    private UUID id = UUID.randomUUID();
    @Column(name = "tenant_id", nullable = false) private UUID tenantId;
    @Column(name = "client_id", nullable = false) private UUID clientId;
    @Column(name = "candidate_id", nullable = false) private UUID candidateId;
    @Column(name = "role_title", nullable = false) private String roleTitle;
    @Column(name = "start_date", nullable = false) private LocalDate startDate;
    @Column(name = "end_date") private LocalDate endDate;
    @Column(name = "pay_rate", nullable = false) private BigDecimal payRate;
    @Column(name = "bill_rate", nullable = false) private BigDecimal billRate;
    @Column(name = "overtime_after_hours", nullable = false) private BigDecimal overtimeAfterHours;
    @Column(name = "overtime_pay_mult", nullable = false) private BigDecimal overtimePayMult;
    @Column(name = "overtime_bill_mult", nullable = false) private BigDecimal overtimeBillMult;
    @Column(name = "sunday_pay_mult", nullable = false) private BigDecimal sundayPayMult = BigDecimal.ONE;
    @Column(name = "sunday_bill_mult", nullable = false) private BigDecimal sundayBillMult = BigDecimal.ONE;
    @Column(name = "holiday_pay_mult", nullable = false) private BigDecimal holidayPayMult = BigDecimal.ONE;
    @Column(name = "holiday_bill_mult", nullable = false) private BigDecimal holidayBillMult = BigDecimal.ONE;
    @Column(name = "status", nullable = false) private String status = "ACTIVE"; // ACTIVE | ENDED
    @Column(name = "notes") private String notes;
    @Column(name = "created_by_name") private String createdByName;
    @Column(name = "created_at", nullable = false, updatable = false) private Instant createdAt;
    @Column(name = "updated_at", nullable = false) private Instant updatedAt;
    @Version private Long version;

    /** Without Sunday or holiday premiums (1.00). */
    public static RecAgencyTempAssignment create(UUID tenantId, UUID clientId, UUID candidateId, String roleTitle, LocalDate start, LocalDate end,
                                                 BigDecimal payRate, BigDecimal billRate, BigDecimal overtimeAfter, BigDecimal payMult,
                                                 BigDecimal billMult, String notes, String createdByName) {
        return create(tenantId, clientId, candidateId, roleTitle, start, end,
                new RecAgencyTempRules.Terms(payRate, billRate, overtimeAfter, payMult, billMult, BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE),
                notes, createdByName);
    }

    public static RecAgencyTempAssignment create(UUID tenantId, UUID clientId, UUID candidateId, String roleTitle, LocalDate start, LocalDate end,
                                                 RecAgencyTempRules.Terms terms, String notes, String createdByName) {
        RecAgencyTempAssignment a = new RecAgencyTempAssignment();
        a.tenantId = tenantId;
        a.clientId = clientId;
        a.candidateId = candidateId;
        a.createdByName = createdByName;
        a.createdAt = Instant.now();
        a.setTerms(roleTitle, start, end, terms, notes);
        return a;
    }

    /** Changes the dates, rates and notes. Rates changed here apply to weeks approved from now on, never to weeks already approved. */
    public void setTerms(String roleTitle, LocalDate start, LocalDate end, BigDecimal payRate, BigDecimal billRate,
                         BigDecimal overtimeAfter, BigDecimal payMult, BigDecimal billMult, String notes) {
        setTerms(roleTitle, start, end, new RecAgencyTempRules.Terms(payRate, billRate, overtimeAfter, payMult, billMult,
                sundayPayMult, sundayBillMult, holidayPayMult, holidayBillMult), notes);
    }

    public void setTerms(String roleTitle, LocalDate start, LocalDate end, RecAgencyTempRules.Terms terms, String notes) {
        if (roleTitle == null || roleTitle.isBlank()) throw new IllegalArgumentException("Role title is required");
        if (roleTitle.trim().length() > 150) throw new IllegalArgumentException("Role title is too long");
        if (start == null) throw new IllegalArgumentException("Start date is required");
        if (end != null && end.isBefore(start)) throw new IllegalArgumentException("The end date is before the start date");
        if (notes != null && notes.length() > 1000) throw new IllegalArgumentException("Notes are too long (1000 characters at most)");
        RecAgencyTempRules.checkTerms(terms);
        this.roleTitle = roleTitle.trim();
        this.startDate = start;
        this.endDate = end;
        this.payRate = terms.payRate();
        this.billRate = terms.billRate();
        this.overtimeAfterHours = terms.overtimeAfter();
        this.overtimePayMult = terms.overtimePayMult();
        this.overtimeBillMult = terms.overtimeBillMult();
        this.sundayPayMult = terms.sundayPayMult();
        this.sundayBillMult = terms.sundayBillMult();
        this.holidayPayMult = terms.holidayPayMult();
        this.holidayBillMult = terms.holidayBillMult();
        this.notes = notes == null || notes.isBlank() ? null : notes.trim();
        this.updatedAt = Instant.now();
    }

    public RecAgencyTempRules.Terms terms() {
        return new RecAgencyTempRules.Terms(payRate, billRate, overtimeAfterHours, overtimePayMult, overtimeBillMult,
                sundayPayMult, sundayBillMult, holidayPayMult, holidayBillMult);
    }

    public boolean isActive() {
        return "ACTIVE".equals(status);
    }

    public void end(LocalDate on) {
        if (!isActive()) throw new IllegalStateException("This assignment has already ended");
        if (on == null || on.isBefore(startDate)) throw new IllegalArgumentException("The end date is before the start date");
        this.endDate = on;
        this.status = "ENDED";
        this.updatedAt = Instant.now();
    }
}
