package za.co.handyflow.platform.complianceservices.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.complianceservices.domain.repository.ComplianceObligationRepository;
import za.co.handyflow.platform.complianceservices.dto.ObligationDtos.CreateObligationRequest;
import za.co.handyflow.platform.shared.TenantId;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Adds the South African starter obligations that are not there yet. Never changes or replaces one the practice already has. */
@Service
@RequiredArgsConstructor
public class StarterCatalogueService {

    private final ComplianceObligationService obligations;
    private final ComplianceObligationRepository repository;

    public record Result(List<String> added, List<String> alreadyThere) {}

    public Result install(TenantId tenantId, UUID by) {
        List<String> added = new ArrayList<>(), there = new ArrayList<>();
        for (CreateObligationRequest r : StarterCatalogue.all()) {
            if (repository.findByCode(tenantId, r.code()).isPresent()) { there.add(r.code()); continue; }
            obligations.create(tenantId, r, by);
            added.add(r.code());
        }
        return new Result(added, there);
    }
}
