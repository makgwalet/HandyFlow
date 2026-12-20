package za.co.handyflow.platform.pos.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.identity.TenantFacade;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.RateLimiter;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.UUID;

/** POS-5: emails a sale document, a credit note or a Z-report as a PDF to one address, from the business's name. */
@Service
@RequiredArgsConstructor
public class PosDocumentMailService {

    public record MailRequest(String to, String message, String format, String buyerName, String buyerAddress, String buyerVat) {}

    private static final int PER_HOUR = 30;

    private final PosDocumentService documents;
    private final EmailService email;
    private final TenantFacade tenants;
    private final RateLimiter rateLimiter;

    private static HandyFlowException bad(String m) { return new HandyFlowException(m, HttpStatus.BAD_REQUEST, "POS_EMAIL_INVALID"); }

    private void check(TenantId t, MailRequest r) {
        String p = PosMailRules.addressProblem(r == null ? null : r.to());
        if (p == null) p = PosMailRules.messageProblem(r.message());
        if (p != null) throw bad(p);
        UUID user = TenantContext.getCurrentUserId();
        // A till could otherwise be used to send mail to anyone: a cap per person per hour.
        if (!rateLimiter.tryConsume("pos:email:" + t.getValue() + ":" + user, PER_HOUR, 3_600_000L)) {
            throw new HandyFlowException("Too many emails sent from the till this hour. Try again later.", HttpStatus.TOO_MANY_REQUESTS, "POS_EMAIL_LIMIT");
        }
    }

    private String company(TenantId t) { return tenants.findTenantDetails(t).map(d -> d.companyName()).orElse(null); }

    public void sendTransaction(TenantId t, UUID id, MailRequest r) {
        check(t, r);
        PosDocumentService.Made m = documents.transactionDoc(t, id, r.format(), r.buyerName(), r.buyerAddress(), r.buyerVat());
        send(t, r, m);
    }

    public void sendZReport(TenantId t, UUID sessionId, MailRequest r) {
        check(t, r);
        send(t, r, documents.zReportDoc(t, sessionId, r.format()));
    }

    private void send(TenantId t, MailRequest r, PosDocumentService.Made m) {
        String co = company(t);
        email.sendWithAttachment(r.to().trim(), PosMailRules.subject(co, m.title(), m.number()), PosMailRules.body(co, m.title(), m.number(), r.message()),
                PosMailRules.fileName(m.title(), m.number()), m.pdf());
    }
}
