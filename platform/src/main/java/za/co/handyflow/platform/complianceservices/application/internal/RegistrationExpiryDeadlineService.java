package za.co.handyflow.platform.complianceservices.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.complianceservices.domain.model.ClientComplianceDeadline;
import za.co.handyflow.platform.complianceservices.domain.model.ClientComplianceRegistration;
import za.co.handyflow.platform.complianceservices.domain.model.ExpiryDeadlineRules;
import za.co.handyflow.platform.complianceservices.domain.repository.ClientComplianceDeadlineRepository;
import za.co.handyflow.platform.complianceservices.domain.repository.ClientComplianceRegistrationRepository;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Keeps one renewal deadline per registration expiry date. Safe to run again and again. */
@Service
@RequiredArgsConstructor
public class RegistrationExpiryDeadlineService {

    private final ClientComplianceRegistrationRepository registrations;
    private final ClientComplianceDeadlineRepository deadlines;

    public record Result(int created, int cancelled) {}

    @Transactional
    public Result sync(TenantId tenantId, UUID clientId) {
        List<ClientComplianceRegistration> regs = registrations.findByClient(tenantId, clientId);
        List<ClientComplianceDeadline> mine = deadlines.findLiveByClient(tenantId, clientId).stream()
                .filter(d -> ExpiryDeadlineRules.TYPE.equals(d.getDeadlineType()) && d.getRegistrationId() != null).toList();
        ExpiryDeadlineRules.Plan plan = ExpiryDeadlineRules.plan(
                regs.stream().map(r -> new ExpiryDeadlineRules.Reg(r.getId(), label(r), "ACTIVE".equals(r.getStatus()), r.getExpiryDate())).toList(),
                mine.stream().map(d -> new ExpiryDeadlineRules.Have(d.getId(), d.getRegistrationId(), d.getDueDate(), d.getStatus())).toList());
        Map<UUID, ClientComplianceDeadline> byId = mine.stream().collect(Collectors.toMap(ClientComplianceDeadline::getId, Function.identity()));
        for (ExpiryDeadlineRules.Cancel c : plan.cancel()) {
            ClientComplianceDeadline d = byId.get(c.deadlineId());
            d.cancel(c.reason(), null);
            deadlines.save(d);
        }
        for (ExpiryDeadlineRules.Create c : plan.create()) {
            String text = c.text().length() > 500 ? c.text().substring(0, 500) : c.text();
            deadlines.save(ClientComplianceDeadline.create(tenantId, clientId, c.registrationId(), ExpiryDeadlineRules.TYPE, text, c.due(), null));
        }
        return new Result(plan.create().size(), plan.cancel().size());
    }

    private static String label(ClientComplianceRegistration r) {
        String type = r.getRegistrationType() == null ? "" : r.getRegistrationType().replace('_', ' ').toLowerCase(java.util.Locale.ENGLISH);
        String authority = r.getAuthority() == null ? "" : r.getAuthority().trim();
        String l = (authority + " " + type).trim();
        return l.isEmpty() ? "registration" : l;
    }
}
