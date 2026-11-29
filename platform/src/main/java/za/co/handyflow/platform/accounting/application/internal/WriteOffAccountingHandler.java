package za.co.handyflow.platform.accounting.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.accounting.application.PostingKeys;
import za.co.handyflow.platform.accounting.domain.model.AccAccount;
import za.co.handyflow.platform.accounting.domain.repository.AccAccountRepository;
import za.co.handyflow.platform.accounting.domain.repository.AccBankAccountRepository;
import za.co.handyflow.platform.accounting.domain.rules.BankAccountRules;
import za.co.handyflow.platform.accounting.domain.rules.WriteOffPostingRules;
import za.co.handyflow.platform.accounting.domain.rules.WriteOffPostingRules.Line;
import za.co.handyflow.platform.accounting.domain.rules.WriteOffPostingRules.Role;
import za.co.handyflow.platform.accounting.dto.CreateJournalEntryRequest;
import za.co.handyflow.platform.invoicing.InvoiceWriteOffRecoveredEvent;
import za.co.handyflow.platform.invoicing.InvoiceWriteOffReversedEvent;
import za.co.handyflow.platform.invoicing.InvoiceWrittenOffEvent;
import za.co.handyflow.platform.shared.TenantId;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Posts the three bad-debt journals. Source keys: {@code invoice-writeoff:{invoiceId}:{seq}} (and {@code ...-reversal}), and
 * {@code invoice-writeoff-recovery:{recoveryId}}, so a redelivered event cannot post twice. The two accounts a company may not
 * have yet (1310 VAT bad-debt relief, 4130 Bad debts recovered) are created the first time they are needed.
 * The VAT relief account is an ASSET with subtype VAT, so the ledger-built VAT 201 counts it as input VAT with no further change.
 */
@Slf4j
@Component
@RequiredArgsConstructor
class WriteOffAccountingHandler {

    static final String AR = "1100", BAD_DEBT = "5230", VAT_RELIEF = "1310", RECOVERED = "4130";

    private final AccAccountRepository accountRepo;
    private final AccBankAccountRepository bankAccountRepo;
    private final LedgerPostingService ledgerPosting;

    @ApplicationModuleListener
    void onWrittenOff(InvoiceWrittenOffEvent e) {
        String key = PostingKeys.of("invoicing", "invoice-writeoff", e.invoiceId() + ":" + e.seq());
        post(e.tenantId(), key, "Bad debt written off: " + e.invoiceNumber(), e.invoiceNumber(), e.writtenOffOn(), "ADJUSTMENT",
                WriteOffPostingRules.writeOff(e.amount(), e.vatAmount()), null);
    }

    @ApplicationModuleListener
    void onReversed(InvoiceWriteOffReversedEvent e) {
        String key = PostingKeys.of("invoicing", "invoice-writeoff-reversal", e.invoiceId() + ":" + e.seq());
        post(e.tenantId(), key, "Bad-debt write-off reversed: " + e.invoiceNumber(), e.invoiceNumber(), e.reversedOn(), "ADJUSTMENT",
                WriteOffPostingRules.reversal(e.amount(), e.vatAmount()), null);
    }

    @ApplicationModuleListener
    void onRecovered(InvoiceWriteOffRecoveredEvent e) {
        String key = PostingKeys.of("invoicing", "invoice-writeoff-recovery", e.recoveryId());
        String summary = "Bad debt recovered: " + e.invoiceNumber() + " R " + e.amount();
        UUID bankLedger = null;
        try {
            var bank = e.bankAccountId() == null ? null : bankAccountRepo.findActiveById(e.tenantId(), e.bankAccountId()).orElse(null);
            String problem = BankAccountRules.postingTargetProblem(bank != null, bank != null && bank.isActive(),
                    bank != null && bank.getAccountId() != null, "that received the money");
            if (problem != null) { ledgerPosting.recordFailure(e.tenantId(), key, summary, problem); return; }
            bankLedger = bank.getAccountId();
        } catch (Exception ex) {
            ledgerPosting.recordUnexpectedFailure(e.tenantId(), key, summary, ex);
            return;
        }
        post(e.tenantId(), key, summary, e.reference() != null ? e.reference() : e.invoiceNumber(), e.receivedOn(), "PAYMENT",
                WriteOffPostingRules.recovery(e.amount(), e.vatAmount()), bankLedger);
    }

    private void post(TenantId tenant, String key, String summary, String reference, java.time.LocalDate date, String entryType, List<Line> lines, UUID bankLedger) {
        try {
            Map<Role, UUID> accounts = new HashMap<>();
            for (Line l : lines) {
                if (accounts.containsKey(l.role())) continue;
                UUID id = l.role() == Role.BANK ? bankLedger : account(tenant, l.role());
                if (id == null) {
                    ledgerPosting.recordFailure(tenant, key, summary, "The chart of accounts has no account for " + l.role() + ". Post it by hand, then dismiss this");
                    return;
                }
                accounts.put(l.role(), id);
            }
            List<CreateJournalEntryRequest.JournalLineRequest> out = new ArrayList<>();
            for (Line l : lines) out.add(new CreateJournalEntryRequest.JournalLineRequest(accounts.get(l.role()), summary, l.debit(), l.credit()));
            ledgerPosting.postOnceOrRecord(tenant, key, new CreateJournalEntryRequest(date, summary, reference, entryType, out));
            log.info("[Accounting] Posted {} tenant={}", summary, tenant);
        } catch (Exception ex) {
            ledgerPosting.recordUnexpectedFailure(tenant, key, summary, ex);
            log.error("[Accounting] Failed to post {} tenant={}: {}", summary, tenant, ex.getMessage(), ex);
        }
    }

    private UUID account(TenantId tenant, Role role) {
        return switch (role) {
            case RECEIVABLE -> find(tenant, AR);
            case BAD_DEBT -> find(tenant, BAD_DEBT);
            case VAT_RELIEF -> findOrCreate(tenant, VAT_RELIEF, "VAT Bad-Debt Relief", "ASSET", "VAT");
            case RECOVERED -> findOrCreate(tenant, RECOVERED, "Bad Debts Recovered", "INCOME", "OTHER");
            case BANK -> null;
        };
    }

    private UUID find(TenantId tenant, String code) {
        return accountRepo.findAllActive(tenant).stream().filter(a -> code.equals(a.getAccountCode())).map(AccAccount::getId).findFirst().orElse(null);
    }

    private UUID findOrCreate(TenantId tenant, String code, String name, String type, String subtype) {
        UUID id = find(tenant, code);
        if (id != null) return id;
        return accountRepo.save(AccAccount.create(tenant, code, name, type, subtype, true)).getId();
    }
}
