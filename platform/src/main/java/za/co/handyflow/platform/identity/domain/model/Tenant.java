package za.co.handyflow.platform.identity.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import za.co.handyflow.platform.identity.TenantCreatedEvent;
import za.co.handyflow.platform.shared.AggregateRoot;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.Map;

@Entity
@Table(name = "tenants")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
// WHY protected constructor?
// JPA needs a no-arg constructor to instantiate entities via reflection.
// Making it protected prevents accidental direct instantiation —
// force callers to use our factory method which enforces business rules.
public class Tenant extends AggregateRoot<Tenant> {

    @Column(nullable = false)
    private String name;

    @Column(nullable = false, unique = true)
    private String slug;

    // ← NO @Enumerated here
    @Column(nullable = false, unique = true)
    private String email;

    // @Enumerated ONLY on status — nowhere else
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TenantStatus status;

    public enum TenantStatus {
        TRIAL, ACTIVE, SUSPENDED, CANCELLED
    }

    @Column(name = "vat_number")
    private String vatNumber;

    private String phone;


    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private Map<String, String> address;

    @Column(name = "logo_url")
    private String logoUrl;

    @Column(name = "bank_name")
    private String bankName;

    @Column(name = "bank_account")
    private String bankAccount;

    @Column(name = "bank_branch")
    private String bankBranch;

    @Column(name = "payment_terms")
    private String paymentTerms;

    @Column(name = "trading_name")
    private String tradingName;

    // NEW: registration metadata, set once at signup — see
    // V_tenant_registration_metadata.sql for the full reasoning.
    // Deliberately just storage: businessType is descriptive only, and
    // promoCode is recorded as entered, not validated or applied.
    @Column(name = "business_type")
    private String businessType;

    /** "How many people work here?" as answered at sign-up (V1527); null for companies from before that. */
    @Column(name = "size_band")
    private String sizeBand;

    public void recordSizeBand(String sizeBand) { this.sizeBand = sizeBand; }

    @Column(name = "promo_code")
    private String promoCode;

    // NEW: dedicated billing contact, separate from the tenant's own
    // login/notification email. Set via Settings by the tenant admin —
    // see updateBillingContact() below and TenantController's new
    // endpoint. Null by default; resolvers using this field must fall
    // back to something else when it's unset, never assume it's always
    // populated.
    @Column(name = "billing_email")
    private String billingEmail;

    @Column(name = "billing_contact_name")
    private String billingContactName;

    @Column(name = "billing_phone")
    private String billingPhone;

    // Short, stable, tenant-chosen code used as the tenant segment of every
    // generated document number (e.g. "FPS" -> "FPS-INV-2026-000001"). See
    // TenantNumberingEngine for how this is assigned/resolved and why it is
    // deliberately NOT derived dynamically from `name` on every read (a
    // company name can change; a document code, once numbering has started
    // against it, must not).
    @Column(name = "document_code", length = 8)
    private String documentCode;

    public void assignDocumentCode(String documentCode) {
        // Only the engine calls this, and only when this tenant has none —
        // see TenantNumberingEngine.resolveDocumentCode. Deliberately no
        // "change code" path here: changing it after documents already
        // carry the old code would make historical numbers misleading.
        if (this.documentCode != null) {
            throw new IllegalStateException(
                    "Tenant " + getId() + " already has a document code (" + this.documentCode
                            + "); document codes are immutable once assigned.");
        }
        this.documentCode = documentCode;
    }

    // WHY a static factory method instead of a public constructor?
    // Factory methods have NAMES — "register" tells you the intent.
    // They can enforce business rules before the object exists.
    // They can register domain events as part of creation.
    public static Tenant register(String name, String slug, String email, String phone,
                                  String businessType, String promoCode,
                                  java.util.List<String> moduleKeys) {
        validateSlug(slug);

        Tenant tenant = new Tenant();

        tenant.initTenantId(TenantId.of(tenant.getId()));
        tenant.name = name;
        tenant.slug = slug.toLowerCase().trim();
        tenant.email = email.toLowerCase().trim();
        tenant.phone = phone;
        tenant.businessType = businessType;
        tenant.promoCode = promoCode;
        tenant.status = TenantStatus.TRIAL;

        // Register domain event — Spring Data publishes this after save()
        tenant.registerEvent(TenantCreatedEvent.of(tenant.getTenantId(), name, email, tenant.getId(), moduleKeys));

        return tenant;
    }

    public void activate() {
        if (this.status == TenantStatus.CANCELLED){
            throw new IllegalStateException("Cannot activate a cancelled tenant");
        }
        this.status = TenantStatus.ACTIVE;
    }

    public void suspend() {
        this.status = TenantStatus.SUSPENDED;
    }

    public boolean isActive() {
        return this.status == TenantStatus.ACTIVE ||
                this.status == TenantStatus.TRIAL;
    }

    private static void validateSlug(String slug) {
        if (slug == null || !slug.matches("^[a-z0-9-]{3,100}$")) {
            throw new IllegalArgumentException(
                    "Slug must be 3-100 characters, lowercase letters, numbers and hyphens only"
            );
        }
    }

    public void updateCompanyDetails(String vatNumber, String phone, String email,
                                     Map<String, String> address, String bankName,
                                     String bankAccount, String bankBranch,
                                     String paymentTerms) {
        this.vatNumber    = vatNumber;
        this.phone        = phone;
        this.email        = email;
        this.address      = address;
        this.bankName     = bankName;
        this.bankAccount  = bankAccount;
        this.bankBranch   = bankBranch;
        this.paymentTerms = paymentTerms;
        //this.updatedAt    = Instant.now();
    }

    public void updateProfile(String name, String phone, String vatNumber,
                              Map<String, String> address, String bankName,
                              String bankAccount, String bankBranch,
                              String paymentTerms) {
        if (name != null && !name.isBlank()) this.name = name;
        if (phone != null)        this.phone = phone;
        if (vatNumber != null)    this.vatNumber = vatNumber;
        if (address != null)      this.address = address;
        if (bankName != null)     this.bankName = bankName;
        if (bankAccount != null)  this.bankAccount = bankAccount;
        if (bankBranch != null)   this.bankBranch = bankBranch;
        if (paymentTerms != null) this.paymentTerms = paymentTerms;
        //this.updatedAt = Instant.now();
    }

    // From Settings, where empty means empty: unlike updateProfile above, null clears a field.
    public void changeDetails(String name, String vatNumber, String phone) { this.name = name; this.vatNumber = vatNumber; this.phone = phone; }

    /** Parts that Settings does not know are kept. */
    public void changeAddress(Map<String, String> parts) {
        Map<String, String> all = new java.util.LinkedHashMap<>(this.address == null ? Map.of() : this.address);
        parts.forEach((k, v) -> { if (v == null) all.remove(k); else all.put(k, v); });
        this.address = all;
    }

    public void changeBank(String name, String account, String branch, String terms) { this.bankName = name; this.bankAccount = account; this.bankBranch = branch; this.paymentTerms = terms; }

    public void updateLogo(String logoUrl) {
        this.logoUrl = logoUrl;
        //this.updatedAt = Instant.now();
    }

    public void updateBillingContact(String billingEmail, String billingContactName, String billingPhone) {
        this.billingEmail       = billingEmail;
        this.billingContactName = billingContactName;
        this.billingPhone       = billingPhone;
    }
}

