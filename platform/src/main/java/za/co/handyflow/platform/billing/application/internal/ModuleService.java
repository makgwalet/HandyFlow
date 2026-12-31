package za.co.handyflow.platform.billing.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.admin.DiscountFacade;
import za.co.handyflow.platform.admin.TierBillingFacade;
import za.co.handyflow.platform.billing.domain.model.ModuleCatalogue;
import za.co.handyflow.platform.billing.domain.model.TenantModule;
import za.co.handyflow.platform.billing.domain.repository.ModuleCatalogueRepository;
import za.co.handyflow.platform.billing.domain.repository.TenantModuleRepository;
import za.co.handyflow.platform.billing.dto.*;
import za.co.handyflow.platform.shared.BusinessTime;
import za.co.handyflow.platform.shared.EntitlementChanges;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ModuleRecords;
import za.co.handyflow.platform.shared.TenantId;
import org.springframework.jdbc.core.JdbcTemplate;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import java.util.List;
import java.util.UUID;

/**
 * FIX: Discount Engine wiring session, Piece A. activateModule() now
 * resolves and locks in a discount at activation time via
 * admin.DiscountFacade — your confirmed decision (Option A): stored on
 * TenantModule itself (discountPct/discountSource), not recomputed on
 * later invoice cycles, and the volume-tier this resolves to is locked
 * in too, not re-evaluated as the tenant's module count changes in
 * future months. See DiscountFacade's own class Javadoc for why billing
 * reaches admin through a facade rather than calling AdminDiscountService
 * directly (billing's package-info didn't have admin in its allowed
 * dependencies at all before this session).
 * <p>
 * Does NOT touch resolveDiscount()'s own resolution logic — Partnership
 * > Volume > Code priority, non-stacking, all exactly as before. This
 * is wiring, not a redesign, per this session's own explicit instruction.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ModuleService {

    private final ModuleCatalogueRepository catalogueRepo;
    private final TenantModuleRepository    tenantModuleRepo;
    private final JdbcTemplate jdbc;
    private final DiscountFacade discountFacade;
    private final TrialSettings trial;
    private final TierBillingFacade tiers;
    private final java.time.Clock clock;
    private final ModuleImpact impact;

    // ── Catalogue ─────────────────────────────────────────────────────────────

    /**
     * A module change changes what the tenant's tokens may carry, so earlier tokens go
     * stale (tenants.token_version, the "tcv" claim). Plain SQL keeps billing free of an
     * identity dependency, and a failure here never blocks the module change.
     */
    private void invalidateTokens(TenantId tenantId) {
        try {
            jdbc.update("UPDATE tenants SET token_version = token_version + 1 WHERE id = ?", tenantId.getValue());
        } catch (Exception e) {
            log.warn("TOKEN-VERSION could not bump tenant {}: {}", tenantId, e.getMessage());
        }
        EntitlementChanges.of(tenantId.getValue());
    }

    private LocalDate today() { return LocalDate.ofInstant(clock.instant(), BusinessTime.DEFAULT_ZONE); }

    /** 23:59:59 on the last paid day, so that the date shown is that day. */
    private static Instant lastMoment(LocalDate dayAfter) { return dayAfter.atStartOfDay(BusinessTime.DEFAULT_ZONE).toInstant().minusSeconds(1); }

    @Transactional(readOnly = true)
    public List<ModuleCatalogueResponse> getCatalogue() {
        return catalogueRepo.findAllActive().stream()
                .map(this::toCatalogueResponse)
                .toList();
    }

    // ── Tenant modules ────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<TenantModuleResponse> getTenantModules(TenantId tenantId) {
        return tenantModuleRepo.findActiveByTenant(tenantId.getValue())
                .stream()
                .map(m -> toTenantModuleResponse(m, tenantId))
                .toList();
    }

    @Transactional
    public TenantModuleResponse activateModule(TenantId tenantId,
                                               String moduleKey,
                                               String discountCode,
                                               UUID activatedBy) {
        invalidateTokens(tenantId);
        // Validate module exists
        ModuleCatalogue catalogue = catalogueRepo.findByKey(moduleKey)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Unknown module: " + moduleKey));

        mayAdd(tenantId, catalogue);

        // Check if already active
        var existing = tenantModuleRepo.findByTenantAndKey(
                tenantId.getValue(), moduleKey);

        TenantModule module;
        if (existing.isPresent()) {
            module = existing.get();
            // A trial that has run out is not "already active", even before the nightly job has closed it.
            if ("ACTIVE".equals(module.getStatus()) || ("TRIAL".equals(module.getStatus()) && module.isAccessible())) {
                log.info("Module {} already active for tenant={}", moduleKey, tenantId);
                return toTenantModuleResponse(module, tenantId);
            }
            mustBeOnSale(catalogue);
            if (!module.isAccessible()) endPriceHold(tenantId, moduleKey);
            if (module.isLegacyOnly()) {
                Instant now = Instant.now(), trialEnd = trialEnd(tenantId, now);
                module.startFirst(trialEnd.isAfter(now) ? trialEnd : null);
            } else {
                // Re-activate cancelled/suspended module, or subscribe after a trial: straight to ACTIVE, the trial is a one-time offer
                module.activate();
            }
        } else {
            mustBeOnSale(catalogue);
            Instant now = Instant.now(), trialEnd = trialEnd(tenantId, now);
            module = trialEnd.isAfter(now)
                    ? TenantModule.createTrial(tenantId.getValue(), moduleKey, trialEnd)
                    : TenantModule.createActive(tenantId.getValue(), moduleKey);
        }

        // FIX: Discount Engine wiring, Piece A. Resolved once here,
        // covering both branches above (fresh creation AND
        // re-activation) — a returning tenant with a valid partnership
        // discount or a fresh discount code gets it recorded exactly
        // the same as a brand-new activation. Zero-pct/"NONE" results
        // (the normal case — most activations have no applicable
        // discount) leave discountPct/discountSource null, matching
        // every pre-existing TenantModule row's own correct default
        // state.
        DiscountFacade.DiscountOutcome discount = discountFacade.resolveAndRecordDiscount(
                tenantId.getValue(), moduleKey, discountCode, catalogue.getMonthlyPrice(), activatedBy);
        if (discount.pct() != null && discount.pct().compareTo(BigDecimal.ZERO) > 0) {
            module.applyDiscount(discount.pct(), discount.source());
        }

        tenantModuleRepo.save(module);
        if ("ACTIVE".equals(module.getStatus())) tiers.moduleStarted(tenantId.getValue(), moduleKey, today());
        log.info("Activated module={} tenant={} status={} discount={}",
                moduleKey, tenantId, module.getStatus(),
                discount.pct() != null && discount.pct().compareTo(BigDecimal.ZERO) > 0
                        ? discount.source() : "none");
        return toTenantModuleResponse(module, tenantId);
    }

    /** Customers and Catalogue come free and the platform services are always there, so there is nothing to add. (Invoicing has had a row of its own from the start.) */
    private void mayAdd(TenantId tenantId, ModuleCatalogue m) {
        if (!m.isSold() && !"invoicing".equals(m.getKey()))
            throw new HandyFlowException(m.menuName() + " is included. There is nothing to add", HttpStatus.CONFLICT, "ALREADY_INCLUDED");
        if (m.getMinPlatformTier() == null) return;   // nothing is set yet, so nothing is asked
        String tier = jdbc.queryForObject("SELECT usage_tier FROM tenants WHERE id = ?", String.class, tenantId.getValue());
        if (tierTooLow(tier, m.getMinPlatformTier()))
            throw new HandyFlowException(m.menuName() + " needs a higher HandyFlow plan", HttpStatus.FORBIDDEN, "TIER_REQUIRED");
    }

    /** The company gave the module up and takes it again: from today it pays today's price. */
    private void endPriceHold(TenantId tenantId, String moduleKey) {
        java.sql.Date today = java.sql.Date.valueOf(today());
        jdbc.update("DELETE FROM module_price_holds WHERE tenant_id = ? AND module_key = ? AND from_date >= ?", tenantId.getValue(), moduleKey, today);
        jdbc.update("UPDATE module_price_holds SET until_date = ?, ended = 'LEFT' WHERE tenant_id = ? AND module_key = ? AND (until_date IS NULL OR until_date > ?)", today, tenantId.getValue(), moduleKey, today);
    }

    /** Only for adding. Whoever has the module keeps it, and a removal that has not started can still be taken back (ChangeService.undo). */
    private static void mustBeOnSale(ModuleCatalogue m) {
        if (!m.isOnSale()) throw new HandyFlowException(m.menuName() + " cannot be added at the moment", HttpStatus.CONFLICT, "MODULE_NOT_OFFERED");
    }

    private static final List<String> TIERS = List.of("STARTER", "GROWTH", "BUSINESS", "ENTERPRISE");

    /** A company without a tier has no tier limits. */
    public static boolean tierTooLow(String tier, String needed) {
        return tier != null && needed != null && TIERS.contains(tier) && TIERS.indexOf(tier) < TIERS.indexOf(needed);
    }

    /**
     * When a module trial started now would end: after the standard length, but never later than the company's own trial, so everything a new
     * company tries comes to one decision date. A module added two days before that date gets two days. No company trial (already paying), or
     * a failed lookup: the standard length.
     */
    private Instant trialEnd(TenantId tenantId, Instant now) {
        Instant standard = now.plus(trial.length());
        try {
            java.sql.Timestamp pilotEndsAt = jdbc.queryForObject(
                    "SELECT pilot_ends_at FROM subscriptions WHERE tenant_id = ?",
                    java.sql.Timestamp.class, tenantId.getValue());
            return pilotEndsAt == null || pilotEndsAt.toInstant().isAfter(standard) ? standard : pilotEndsAt.toInstant();
        } catch (Exception e) {
            log.warn("Could not resolve account trial end for tenant={}, using the standard trial: {}", tenantId, e.getMessage());
            return standard;
        }
    }

    /** The same decision activateModule() makes, without making it. */
    @Transactional(readOnly = true)
    public ActivationPreviewResponse getActivationPreview(TenantId tenantId, String moduleKey) {
        ModuleCatalogue catalogue = catalogueRepo.findByKey(moduleKey)
                .orElseThrow(() -> new IllegalArgumentException("Unknown module: " + moduleKey));
        Instant end = null;
        if (tenantModuleRepo.findByTenantAndKey(tenantId.getValue(), moduleKey).filter(m -> !m.isLegacyOnly()).isEmpty()) {
            Instant now = Instant.now(), trialEnd = trialEnd(tenantId, now);
            if (trialEnd.isAfter(now)) end = trialEnd;
        }
        return new ActivationPreviewResponse(moduleKey, catalogue.getName(), catalogue.getMonthlyPrice(), end);
    }

    /** Ends this company's trials that have run out and returns their keys. Safe to run again: an ended trial is no longer TRIAL. */
    @Transactional
    public List<String> endExpiredTrials(TenantId tenantId) {
        List<String> ended = jdbc.queryForList(END_TRIALS_SQL, String.class, tenantId.getValue());
        if (ended.isEmpty()) return ended;
        ended.forEach(key -> closeModuleSubscription(tenantId, key));
        invalidateTokens(tenantId);
        return ended;
    }

    static final String END_TRIALS_SQL = """
            UPDATE tenant_modules
               SET status = 'CANCELLED', cancelled_at = NOW(), access_until = trial_ends_at, updated_at = NOW()
             WHERE tenant_id = ? AND status = 'TRIAL' AND trial_ends_at <= NOW()
            RETURNING module_key
            """;

    static final String CLOSE_MODULE_SUBSCRIPTION_SQL = """
            UPDATE module_subscriptions
               SET status = 'CANCELLED', cancelled_at = NOW(), updated_at = NOW(), version = version + 1
             WHERE tenant_id = ? AND LOWER(module_key) = LOWER(?) AND status = 'ACTIVE'
            """;

    /**
     * module_subscriptions is an old second record of access. Nothing reads it for access since V1523; it is still closed so that it does not
     * disagree with tenant_modules if this version has to be rolled back.
     */
    private void closeModuleSubscription(TenantId tenantId, String moduleKey) {
        jdbc.update(CLOSE_MODULE_SUBSCRIPTION_SQL, tenantId.getValue(), moduleKey);
    }

    @Transactional(readOnly = true)
    public String moduleName(String moduleKey) {
        return catalogueRepo.findByKey(moduleKey).map(ModuleCatalogue::getName).orElse(moduleKey);
    }

    /** Cannot be added at the moment; see V1545. */
    @Transactional(readOnly = true)
    public boolean notOffered(String moduleKey) { return catalogueRepo.findByKey(moduleKey).filter(m -> !m.isOnSale()).isPresent(); }

    @Transactional
    public void activateModules(TenantId tenantId, List<String> moduleKeys, UUID activatedBy) {
        for (String key : moduleKeys) {
            try {
                // FIX: Discount Engine wiring — batch activation (e.g.
                // onboarding, activating several modules together) has
                // no per-module discount code concept, matching this
                // method's own pre-existing shape (no discountCode
                // parameter here either) — discountCode is null for
                // every module in the batch. Partnership/volume
                // discounts still resolve and apply normally; only a
                // one-time CODE specifically requires the single-module
                // activateModule() call to supply one.
                activateModule(tenantId, key, null, activatedBy);
            } catch (Exception e) {
                log.warn("Failed to activate module={} for tenant={}: {}",
                        key, tenantId, e.getMessage());
            }
        }
    }

    @Transactional
    public void cancelModule(TenantId tenantId, String moduleKey) {
        invalidateTokens(tenantId);
        tenantModuleRepo.findByTenantAndKey(tenantId.getValue(), moduleKey)
                .ifPresent(m -> {
                    LocalDate until = tiers.paidUntil(tenantId.getValue(), moduleKey, today());
                    m.cancel(lastMoment(until));
                    m.endLegacyAccess();
                    tenantModuleRepo.save(m);
                    tiers.end(tenantId.getValue(), moduleKey, until, "Module cancelled");
                    closeModuleSubscription(tenantId, moduleKey);
                    log.info("Cancelled module={} tenant={}", moduleKey, tenantId);
                });
    }

    // NEW: called when an account's own trial/subscription ends (see
    // SubscriptionService.suspendExpiredPilots()/suspendGraceExpired()).
    // Confirmed via real data this was genuinely needed: without it, a
    // module still sitting in TRIAL status (not yet expired, not yet
    // cancelled) at the exact moment the account gets suspended stays in
    // that ambiguous state indefinitely — meaning if the account is ever
    // reactivated later, that module could silently reappear as
    // accessible again with no explicit re-activation decision, purely
    // because its own trial happened not to have expired yet. Matches
    // the explicit direction this was built to: when the account trial
    // ends, every module trial ends with it, together — not staggered,
    // not left dangling, no silent survivors.
    //
    // Reuses the same findByTenantAndKey + cancel() pattern
    // cancelModule() already uses above, rather than a raw bulk SQL
    // update, so any side effects the entity's own cancel() method has
    // (timestamps, domain events, whatever else it does) aren't bypassed
    // — only the read-only lookup of which keys need cancelling goes
    // through jdbc directly.
    @Transactional
    public void cancelAllTrialModules(TenantId tenantId) {
        invalidateTokens(tenantId);
        List<String> trialModuleKeys = jdbc.queryForList(
                "SELECT module_key FROM tenant_modules WHERE tenant_id = ? AND status = 'TRIAL'",
                String.class, tenantId.getValue());

        for (String moduleKey : trialModuleKeys) {
            try {
                tenantModuleRepo.findByTenantAndKey(tenantId.getValue(), moduleKey)
                        .ifPresent(module -> {
                            module.cancel(Instant.now());
                            tenantModuleRepo.save(module);
                            closeModuleSubscription(tenantId, moduleKey);
                        });
            } catch (Exception e) {
                log.warn("Failed to cancel trial module={} for tenant={}: {}", moduleKey, tenantId, e.getMessage());
            }
        }

        log.info("Cancelled {} trial module(s) for tenant={} — account trial/subscription ended",
                trialModuleKeys.size(), tenantId);
    }

    @Transactional(readOnly = true)
    public boolean hasAccess(TenantId tenantId, String moduleKey) {
        return tenantModuleRepo.hasAccess(tenantId.getValue(), moduleKey);
    }

    /** Not in a transaction: a module whose count fails must not stop the rest. */
    public CancelPreviewResponse getCancelPreview(TenantId tenantId, String moduleKey) {
        UUID tenant = tenantId.getValue();
        Instant accessUntil = tenantModuleRepo.findByTenantAndKey(tenant, moduleKey)
                .map(m -> m.accessUntilIfCancelled(lastMoment(tiers.paidUntil(tenant, moduleKey, today())))).orElse(null);
        List<ModuleRecords.Count> counts = impact.records(tenant, moduleKey).orElse(null);
        Long total = counts == null ? null : counts.stream().mapToLong(ModuleRecords.Count::count).sum();
        return new CancelPreviewResponse(moduleKey, moduleName(moduleKey), total, recordsMessage(total), accessUntil,
                counts == null ? List.of() : counts, impact.people(tenant).getOrDefault(moduleKey, 0), impact.linked(tenant, moduleKey));
    }

    static String recordsMessage(Long total) {
        if (total == null) return "We could not count the records in this module just now. Whatever is there is kept.";
        if (total == 0) return "Nothing has been entered in this module yet.";
        return total + (total == 1 ? " record is kept and comes back" : " records are kept and come back") + " when you add the module again.";
    }

    // ── Mappers ───────────────────────────────────────────────────────────────

    private ModuleCatalogueResponse toCatalogueResponse(ModuleCatalogue m) {
        return new ModuleCatalogueResponse(m.getId(), m.getKey(), m.getName(),
                m.getDescription(), m.getMonthlyPrice(), m.getCurrency(),
                m.getIcon(), m.getCategory(), m.getSortOrder(), trial.days(),
                m.menuName(), m.getSummary(), m.getColour(), m.getKind(), m.getAudience(), m.isAtSignup(), m.isFreeOnPurpose());
    }

    private TenantModuleResponse toTenantModuleResponse(TenantModule m,
                                                        TenantId tenantId) {
        ModuleCatalogue c = catalogueRepo.findByKey(m.getModuleKey()).orElse(null);
        String key = m.getModuleKey();
        return new TenantModuleResponse(m.getId(), key, c == null ? key : c.getName(), c == null ? null : c.getDescription(),
                c == null ? null : c.getMonthlyPrice(), m.getStatus(), m.getTrialEndsAt(), m.getActivatedAt(),
                m.isAccessible(), c == null ? key : c.menuName(), c == null ? null : c.getSummary(), c == null ? null : c.getIcon(), c == null ? null : c.getColour());
    }
}
