package za.co.handyflow.platform.identity.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.identity.TenantDetails;
import za.co.handyflow.platform.identity.TenantFacade;
import za.co.handyflow.platform.identity.domain.repository.TenantRepository;
import za.co.handyflow.platform.identity.domain.repository.TenantUiPreferencesRepository;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
class TenantFacadeImpl implements TenantFacade {

    private final TenantRepository tenantRepository;
    private final TenantUiPreferencesRepository uiPreferencesRepository;

    @Override
    @Transactional(readOnly = true)
    public Optional<TenantId> findTenantIdBySlug(String slug) {
        if (slug == null || slug.isBlank()) return Optional.empty();
        return tenantRepository.findBySlug(slug.trim().toLowerCase(java.util.Locale.ROOT)).filter(t -> t.isActive()).map(t -> TenantId.of(t.getId()));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<TenantDetails> findTenantDetails(TenantId tenantId) {
        return tenantRepository.findById(tenantId.getValue())
                .map(t -> new TenantDetails(
                        t.getId(),
                        t.getName(),
                        t.getSlug(),
                        t.getVatNumber(),
                        t.getPhone(),
                        t.getEmail(),
                        t.getAddress(),
                        t.getLogoUrl(),
                        t.getBankName(),
                        t.getBankAccount(),
                        t.getBankBranch(),
                        t.getPaymentTerms(),
                        t.getBillingEmail(),
                        t.getBillingContactName(),
                        t.getBillingPhone()
                ));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<String> findBrandColor(TenantId tenantId) {
        return uiPreferencesRepository.findById(tenantId.getValue())
                .map(p -> p.getBrandColor().name());
    }

    @Override
    @Transactional(readOnly = true)
    public List<TenantDetails> findAllActive() {
        return tenantRepository.findAll().stream()
                .map(t -> new TenantDetails(
                        t.getId(),
                        t.getName(),
                        t.getSlug(),
                        t.getVatNumber(),
                        t.getPhone(),
                        t.getEmail(),
                        t.getAddress(),
                        t.getLogoUrl(),
                        t.getBankName(),
                        t.getBankAccount(),
                        t.getBankBranch(),
                        t.getPaymentTerms(),
                        t.getBillingEmail(),
                        t.getBillingContactName(),
                        t.getBillingPhone()
                ))
                .filter(td -> td.email() != null && !td.email().isBlank())
                .toList();
    }
}
