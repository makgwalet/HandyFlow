package za.co.handyflow.platform.fleet.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.fleet.domain.model.LogbookIssue;
import za.co.handyflow.platform.fleet.domain.repository.LogbookIssueRepository;
import za.co.handyflow.platform.fleet.domain.repository.VehicleRepository;
import za.co.handyflow.platform.fleet.dto.IssueLogbookRequest;
import za.co.handyflow.platform.fleet.dto.LogbookIssueResponse;
import za.co.handyflow.platform.shared.FileStorageService;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

/**
 * Issuing a SARS logbook freezes it: the PDF is stored as handed over and listed against the vehicle. Downloading an issued
 * logbook returns that stored file, never a fresh one drawn from today's trips.
 */
@Service
@RequiredArgsConstructor
public class LogbookIssueService {

    private final FleetLogbookService logbookService;
    private final LogbookIssueRepository issueRepository;
    private final VehicleRepository vehicleRepository;
    private final FileStorageService storage;

    @Transactional
    public LogbookIssueResponse issue(TenantId tenantId, UUID vehicleId, UUID userId, IssueLogbookRequest req) {
        vehicleRepository.findActiveById(tenantId, vehicleId)
                .orElseThrow(() -> new ResourceNotFoundException("Vehicle", vehicleId.toString()));
        FleetLogbookService.Rendered r = logbookService.render(tenantId, vehicleId, req.from(), req.to(), req.driverId());
        String problem = LogbookIssueRules.problem(r.summary().tripCount(), r.from(), r.to());
        if (problem != null) throw new IllegalArgumentException(problem);

        String fileName = LogbookIssueRules.fileName(r.docNumber(), r.from(), r.to());
        String key;
        try {
            key = storage.store("fleet/" + tenantId.getValue() + "/" + vehicleId + "/logbooks", fileName, "application/pdf", r.pdf());
        } catch (IOException e) {
            throw new IllegalStateException("The logbook could not be stored", e);
        }
        var s = r.summary();
        LogbookIssue issue = LogbookIssue.issue(tenantId, vehicleId, req.driverId(), r.from(), r.to(), r.docNumber(), key, fileName,
                r.pdf().length, LogbookIssueRules.sha256Hex(r.pdf()), s.openingOdometer(), s.closingOdometer(),
                s.totalKm(), s.businessKm(), s.privateKm(), s.tripCount(), userId);
        issueRepository.save(issue);
        return toResponse(issue);
    }

    @Transactional(readOnly = true)
    public List<LogbookIssueResponse> list(TenantId tenantId, UUID vehicleId) {
        return issueRepository.findByVehicle(tenantId, vehicleId).stream().map(this::toResponse).toList();
    }

    public record Stored(String fileName, byte[] pdf) {}

    @Transactional(readOnly = true)
    public Stored download(TenantId tenantId, UUID vehicleId, UUID issueId) {
        LogbookIssue i = issueRepository.findOne(tenantId, vehicleId, issueId)
                .orElseThrow(() -> new ResourceNotFoundException("Logbook", issueId.toString()));
        try {
            return new Stored(i.getFileName(), storage.retrieve(i.getStorageKey()));
        } catch (IOException e) {
            throw new IllegalStateException("The stored logbook could not be read", e);
        }
    }

    private LogbookIssueResponse toResponse(LogbookIssue i) {
        return new LogbookIssueResponse(i.getId(), i.getVehicleId(), i.getDriverId(), i.getPeriodFrom(), i.getPeriodTo(), i.getDocumentNumber(),
                i.getFileName(), i.getSizeBytes(), LogbookIssueRules.checkCode(i.getSha256()), i.getOpeningOdometer(), i.getClosingOdometer(),
                i.getTotalKm(), i.getBusinessKm(), i.getPrivateKm(), i.getTripCount(), i.getIssuedAt());
    }
}
