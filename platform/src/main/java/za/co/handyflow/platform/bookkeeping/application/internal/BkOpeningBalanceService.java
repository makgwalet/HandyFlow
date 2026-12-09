package za.co.handyflow.platform.bookkeeping.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.bookkeeping.application.internal.BkOpeningRules.Result;
import za.co.handyflow.platform.bookkeeping.application.internal.BkOpeningRules.Row;
import za.co.handyflow.platform.bookkeeping.domain.model.BkAccount;
import za.co.handyflow.platform.bookkeeping.domain.repository.BkAccountRepository;
import za.co.handyflow.platform.bookkeeping.dto.BkJournalEntryResponse;
import za.co.handyflow.platform.bookkeeping.dto.CreateBkJournalEntryRequest;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.util.*;

/**
 * Client take-on: a trial balance as at the opening date becomes ONE balanced DRAFT journal through the ordinary journal service, so the same approval,
 * separation of duties, period and audit rules apply to it as to any other journal. Nothing is balanced or adjusted on the person's behalf.
 */
@Service
@RequiredArgsConstructor
public class BkOpeningBalanceService {
    public record Request(LocalDate date, String description, List<Row> rows) {}
    public record Preview(Result result, boolean alreadyExists) {}

    private final BkAccountRepository accounts;
    private final BkJournalService journals;
    private final BkClientAccessService access;
    private final JdbcTemplate jdbc;

    @Transactional(readOnly = true)
    public Preview preview(TenantId tenant, UUID clientId, Request req) {
        access.require(tenant, clientId);
        return new Preview(BkOpeningRules.check(req.rows(), codes(tenant, clientId).keySet()), exists(tenant, clientId));
    }

    @Transactional
    public BkJournalEntryResponse create(TenantId tenant, UUID clientId, UUID by, Request req) {
        access.require(tenant, clientId);
        if (req.date() == null) throw new HandyFlowException("Give the date the opening balances are as at.", HttpStatus.BAD_REQUEST, "BK_OPENING_DATE");
        if (exists(tenant, clientId)) throw new HandyFlowException("This client already has an opening balances journal. Delete that draft, or reverse it, before making another.", HttpStatus.CONFLICT, "BK_OPENING_EXISTS");
        Map<String, BkAccount> byCode = codes(tenant, clientId);
        Result r = BkOpeningRules.check(req.rows(), byCode.keySet());
        if (!r.ready()) throw new HandyFlowException(String.join(" ", r.problems()), HttpStatus.BAD_REQUEST, "BK_OPENING_NOT_READY");
        List<CreateBkJournalEntryRequest.JournalLineRequest> lines = new ArrayList<>();
        for (BkOpeningRules.Line l : r.lines()) {
            lines.add(new CreateBkJournalEntryRequest.JournalLineRequest(byCode.get(l.code()).getId(), "Opening balance",
                    l.debit().signum() != 0 ? l.debit() : null, l.credit().signum() != 0 ? l.credit() : null));
        }
        String desc = req.description() == null || req.description().isBlank() ? "Opening balances as at " + req.date() : req.description().trim();
        return journals.createJournal(tenant, by, new CreateBkJournalEntryRequest(clientId, req.date(), desc, BkOpeningRules.REFERENCE, "MANUAL", lines));
    }

    private Map<String, BkAccount> codes(TenantId tenant, UUID clientId) {
        Map<String, BkAccount> m = new HashMap<>();
        for (BkAccount a : accounts.findAllForClient(tenant, clientId)) m.put(a.getAccountCode(), a);
        return m;
    }

    private boolean exists(TenantId tenant, UUID clientId) {
        Long n = jdbc.queryForObject("SELECT count(*) FROM bk_journal_entries WHERE tenant_id = ? AND client_id = ? AND reference = ? AND deleted_at IS NULL",
                Long.class, tenant.getValue(), clientId, BkOpeningRules.REFERENCE);
        return n != null && n > 0;
    }
}
