package za.co.handyflow.platform.invoicing.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.invoicing.application.CustomerNoticeFacade;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.email.CustomerEmail;

import java.util.List;

@Service
@RequiredArgsConstructor
class CustomerNoticeFacadeImpl implements CustomerNoticeFacade {

    private final CustomerMailer mailer;

    @Override
    public boolean send(TenantId tenantId, String to, String subject, CustomerEmail.Content content) {
        return mailer.send(tenantId, to, subject, content, List.of());
    }

    @Override
    public boolean sendWithFiles(TenantId tenantId, String to, String subject, CustomerEmail.Content content,
                                 List<za.co.handyflow.platform.shared.EmailService.Attachment> files) {
        return mailer.send(tenantId, to, subject, content, files == null ? List.of() : files);
    }

    @Override
    public String companyName(TenantId tenantId) {
        return mailer.companyName(tenantId).orElse(null);
    }
}
