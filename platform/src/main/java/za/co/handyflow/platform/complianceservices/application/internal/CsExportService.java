package za.co.handyflow.platform.complianceservices.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.complianceservices.domain.model.ClientComplianceDeadline;
import za.co.handyflow.platform.complianceservices.domain.model.ComplianceClient;
import za.co.handyflow.platform.complianceservices.domain.model.CsvRules;
import za.co.handyflow.platform.complianceservices.domain.repository.ClientComplianceDeadlineRepository;
import za.co.handyflow.platform.complianceservices.domain.repository.ComplianceClientRepository;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.util.*;

/** Spreadsheet downloads (CSV, UTF-8 with a byte-order mark so Excel reads accents). Every cell is made safe against spreadsheet formulas by {@link CsvRules}. */
@Service
@RequiredArgsConstructor
public class CsExportService {

    static final int MAX_CLIENTS = 5000;
    static final int PAGE = 500;
    static final int DEADLINE_DAYS = 365;

    private final ComplianceClientRepository clients;
    private final ClientComplianceDeadlineRepository deadlines;

    @Transactional(readOnly = true)
    public String clientsCsv(TenantId tenantId, String status) {
        StringBuilder b = new StringBuilder(CsvRules.BOM);
        b.append(CsvRules.row(List.of("Client", "Legal name", "Trading name", "Registration number", "Entity type", "Tax number", "VAT number", "Status",
                "Onboarding", "Risk", "Industry", "Turnover band", "Contact email", "Contact phone", "Financial year end month")));
        int page = 0, count = 0;
        while (count < MAX_CLIENTS) {
            var p = clients.findAll(tenantId, status, PageRequest.of(page++, PAGE, Sort.by("name")));
            for (ComplianceClient c : p.getContent()) {
                if (count++ >= MAX_CLIENTS) break;
                b.append(CsvRules.row(Arrays.asList(c.getName(), c.getLegalName(), c.getTradingName(), c.getRegistrationNumber(), c.getEntityType(), c.getTaxNumber(),
                        c.getVatNumber(), c.getStatus(), c.getOnboardingStatus(), c.getRiskRating(), c.getIndustry(), c.getTurnoverBand(), c.getContactEmail(),
                        c.getContactPhone(), c.getFinancialYearEndMonth() == null ? null : String.valueOf(c.getFinancialYearEndMonth()))));
            }
            if (!p.hasNext()) break;
        }
        return b.toString();
    }

    /** Every pending deadline from the past up to a year ahead, latest-first by lateness, with the client's name. */
    @Transactional(readOnly = true)
    public String deadlinesCsv(TenantId tenantId, LocalDate today) {
        List<ClientComplianceDeadline> list = new ArrayList<>(deadlines.findPendingDueBy(tenantId, today.plusDays(DEADLINE_DAYS)));
        list.sort(Comparator.comparing(ClientComplianceDeadline::getDueDate));
        Map<UUID, String> names = new HashMap<>();
        for (ClientComplianceDeadline d : list) {
            names.computeIfAbsent(d.getClientId(), id -> clients.findByIdForTenant(tenantId, id).map(ComplianceClient::getName).orElse(""));
        }
        StringBuilder b = new StringBuilder(CsvRules.BOM);
        b.append(CsvRules.row(List.of("Client", "Deadline", "Type", "Due date", "Days from today", "Responsible role")));
        for (ClientComplianceDeadline d : list) {
            long days = java.time.temporal.ChronoUnit.DAYS.between(today, d.getDueDate());
            b.append(CsvRules.row(Arrays.asList(names.get(d.getClientId()), d.getDescription(), d.getDeadlineType(), d.getDueDate().toString(), String.valueOf(days), d.getResponsibleRole())));
        }
        return b.toString();
    }
}
