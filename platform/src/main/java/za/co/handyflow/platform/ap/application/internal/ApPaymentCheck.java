package za.co.handyflow.platform.ap.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.ap.application.SupplierPaymentHoldPort;
import za.co.handyflow.platform.ap.domain.ApPaymentRules;
import za.co.handyflow.platform.ap.domain.model.ApBill;
import za.co.handyflow.platform.ap.domain.model.ApSupplierBanking;
import za.co.handyflow.platform.ap.domain.repository.ApSupplierBankingRepository;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * The one check before money goes to a supplier: when a batch is released, when its bank file is taken, when it is confirmed as paid, and when a single bill is paid.
 * Each bill is approved and not being cancelled, still owes what will be paid, its supplier has bank details that a second person checked, and nothing holds the supplier.
 */
@Component
@RequiredArgsConstructor
class ApPaymentCheck {

    enum Step { RELEASE, EXPORT, CONFIRM, PAY }

    /** @param planned what will be paid; null is what the bill owes now */
    record Line(ApBill bill, BigDecimal planned) {}

    private final ApSupplierBankingRepository bankingRepo;
    private final ApPaymentSettings settings;
    /** SC-3: the module that owns the verified supplier record. Absent when nothing implements it. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private SupplierPaymentHoldPort paymentHold;

    void require(TenantId tenantId, List<Line> lines, Step step) {
        HandyFlowException problem = problem(tenantId, lines, step);
        if (problem != null) throw problem;
    }

    /** Null when the money may go. */
    HandyFlowException problem(TenantId tenantId, List<Line> lines, Step step) {
        Map<String, BigDecimal[]> amounts = new LinkedHashMap<>();
        for (Line line : lines) {
            ApBill bill = line.bill();
            String no = "Bill " + bill.getBillNumber();
            if (bill.isCancelWaiting()) return conflict(no + " is being cancelled. Agree to that, or keep the bill, first", "CANCEL_WAITING");
            if (!ApPaymentRules.payable(bill.getStatus()))
                return new HandyFlowException(no + (" is " + switch (bill.getStatus()) { case "CANCELLED" -> "cancelled"; case "PAID" -> "already paid"; default -> "not approved"; }) + ", so it cannot be paid", HttpStatus.BAD_REQUEST, "BILL_NOT_APPROVED");
            amounts.put(bill.getBillNumber() + " of " + bill.getSupplierName(), new BigDecimal[] { line.planned() == null ? bill.getBalance() : line.planned(), bill.getBalance() });
        }
        String changed = ApPaymentRules.batchProblem(amounts);
        if (changed != null) return conflict(changed, "BATCH_AMOUNTS_CHANGED");

        // Without the stricter checks: as before, details that wait for a check stop the release and the bank file, and missing ones stop nothing.
        boolean strict = settings.strict(tenantId);
        if (!strict && step != Step.RELEASE && step != Step.EXPORT) return null;
        List<String> missing = new ArrayList<>(), waiting = new ArrayList<>();
        Map<String, String> accounts = new LinkedHashMap<>();
        for (Line line : lines) {
            String name = line.bill().getSupplierName();
            if (name == null || name.isBlank()) { missing.add("the supplier of bill " + line.bill().getBillNumber()); continue; }
            ApSupplierBanking details = bankingRepo.findByTenantIdAndSupplierName(tenantId, name).orElse(null);
            if (details == null || blank(details.getAccountNumber())) missing.add(name);
            else if (!details.isVerified()) waiting.add(name);
            accounts.put(name, details == null || details.getAccountNumber() == null ? "" : details.getAccountNumber());
        }
        String problem = ApDutyRules.unverifiedProblem(waiting);
        if (problem != null) return conflict(problem, "BANKING_NOT_CHECKED");
        problem = strict ? ApDutyRules.missingProblem(missing) : null;
        if (problem != null) return conflict(problem, "BANKING_MISSING");
        return held(tenantId, accounts);
    }

    /** A bank change waits at Supply Chain, or the account to be paid is not the one checked there. */
    private HandyFlowException held(TenantId tenantId, Map<String, String> accounts) {
        Map<String, String> held = paymentHold == null ? null : paymentHold.held(tenantId, accounts);
        if (held == null || held.isEmpty()) return null;
        String list = held.entrySet().stream().map(e -> e.getKey() + " (" + e.getValue() + ")").sorted().collect(Collectors.joining("; "));
        return conflict("Payment held: " + list + ". Sort this out under Supply Chain, Suppliers, before paying", "PAYMENT_HELD");
    }

    private static boolean blank(String s) { return s == null || s.isBlank(); }
    private static HandyFlowException conflict(String message, String code) { return new HandyFlowException(message, HttpStatus.CONFLICT, code); }
}
