package za.co.handyflow.platform.accountant;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.accountant.application.internal.FeeNoteRules;
import za.co.handyflow.platform.shared.HandyFlowException;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class FeeNoteRulesTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 8);
    private static final LocalDate INV = LocalDate.of(2026, 12, 1);
    private static BigDecimal r(String s) { return new BigDecimal(s); }
    private static String code(Runnable x) { return assertThrows(HandyFlowException.class, x::run).getErrorCode(); }

    @Test void balanceIsTotalLessPaidAndCredited() {
        assertEquals(r("700.00"), FeeNoteRules.balance(r("1000.00"), r("200.00"), r("100.00")));
        assertEquals(r("0"), FeeNoteRules.balance(r("100"), r("100"), r("50")));
    }

    @Test void onlyDraftChangesStateOnSend() {
        assertTrue(FeeNoteRules.statusChangesOnSend("DRAFT"));
        assertFalse(FeeNoteRules.statusChangesOnSend("PAID"));
    }

    @Test void paidWrittenOffAndCancelledCannotBeSent() {
        for (String s : new String[]{"PAID", "WRITTEN_OFF", "CANCELLED"})
            assertEquals("FEE_NOTE_NOT_SENDABLE", code(() -> FeeNoteRules.checkCanSend(s)));
        FeeNoteRules.checkCanSend("DRAFT"); FeeNoteRules.checkCanSend("PARTIAL"); FeeNoteRules.checkCanSend("OVERDUE");
    }

    @Test void noPaymentOnDraft() {
        assertEquals("FEE_NOTE_IS_DRAFT", code(() -> FeeNoteRules.checkCanPay("DRAFT", r("100"), r("50"), TODAY, INV, TODAY)));
    }

    @Test void noPaymentOnClosedNote() {
        for (String s : new String[]{"PAID", "WRITTEN_OFF", "CANCELLED"})
            assertEquals("FEE_NOTE_CLOSED", code(() -> FeeNoteRules.checkCanPay(s, r("100"), r("50"), TODAY, INV, TODAY)));
    }

    @Test void overpaymentRefused() {
        assertEquals("PAYMENT_EXCEEDS_BALANCE", code(() -> FeeNoteRules.checkCanPay("SENT", r("100"), r("100.01"), TODAY, INV, TODAY)));
        FeeNoteRules.checkCanPay("SENT", r("100"), r("100.00"), TODAY, INV, TODAY);
    }

    @Test void paymentDateRules() {
        assertEquals("PAYMENT_DATE_FUTURE", code(() -> FeeNoteRules.checkCanPay("SENT", r("100"), r("10"), TODAY.plusDays(1), INV, TODAY)));
        assertEquals("PAYMENT_BEFORE_INVOICE", code(() -> FeeNoteRules.checkCanPay("SENT", r("100"), r("10"), INV.minusDays(1), INV, TODAY)));
    }

    @Test void zeroOrNegativePaymentRefused() {
        assertEquals("PAYMENT_AMOUNT_INVALID", code(() -> FeeNoteRules.checkCanPay("SENT", r("100"), r("0"), TODAY, INV, TODAY)));
        assertEquals("PAYMENT_AMOUNT_INVALID", code(() -> FeeNoteRules.checkCanPay("SENT", r("100"), r("-5"), TODAY, INV, TODAY)));
    }

    @Test void onlyDraftsCancel() {
        FeeNoteRules.checkCanCancel("DRAFT");
        assertEquals("FEE_NOTE_NOT_DRAFT", code(() -> FeeNoteRules.checkCanCancel("SENT")));
    }

    @Test void writeOffNeedsOwedAmountAndReason() {
        FeeNoteRules.checkCanWriteOff("PARTIAL", r("10"), "Client liquidated");
        assertEquals("FEE_NOTE_NOT_WRITABLE", code(() -> FeeNoteRules.checkCanWriteOff("DRAFT", r("10"), "Client liquidated")));
        assertEquals("NOTHING_OWED", code(() -> FeeNoteRules.checkCanWriteOff("SENT", r("0"), "Client liquidated")));
        assertEquals("WRITE_OFF_REASON_REQUIRED", code(() -> FeeNoteRules.checkCanWriteOff("SENT", r("10"), " no ")));
    }

    @Test void statusAfterPayment() {
        assertEquals("PAID", FeeNoteRules.statusAfterPayment("SENT", r("100"), r("100"), r("0")));
        assertEquals("PARTIAL", FeeNoteRules.statusAfterPayment("SENT", r("100"), r("40"), r("0")));
        assertEquals("PAID", FeeNoteRules.statusAfterPayment("PARTIAL", r("100"), r("40"), r("60")));
        assertEquals("OVERDUE", FeeNoteRules.statusAfterPayment("OVERDUE", r("100"), r("0"), r("0")));
    }

    // ── Time entries on a fee note (audit ACT-01, patch 1026) ──
    private static final java.util.UUID CLIENT = java.util.UUID.fromString("00000000-0000-0000-0000-0000000000c1");
    private static final java.util.UUID OTHER = java.util.UUID.fromString("00000000-0000-0000-0000-0000000000c2");
    private static final java.util.UUID ENTRY = java.util.UUID.fromString("00000000-0000-0000-0000-0000000000e1");

    @Test void anUnbilledEntryOfTheSameClientMayBeBilled() {
        FeeNoteRules.checkTimeEntry(CLIENT, ENTRY, CLIENT, "UNBILLED");
    }

    @Test void anotherClientsEntryIsRefusedWithABadRequest() {
        HandyFlowException e = assertThrows(HandyFlowException.class, () -> FeeNoteRules.checkTimeEntry(CLIENT, ENTRY, OTHER, "UNBILLED"));
        assertEquals("TIME_ENTRY_OTHER_CLIENT", e.getErrorCode());
        assertEquals(org.springframework.http.HttpStatus.BAD_REQUEST, e.getStatus());
        assertTrue(e.getMessage().contains(ENTRY.toString()));
    }

    @Test void anEntryWithNoClientOrNoFeeNoteClientIsRefused() {
        assertEquals("TIME_ENTRY_OTHER_CLIENT", code(() -> FeeNoteRules.checkTimeEntry(CLIENT, ENTRY, null, "UNBILLED")));
        assertEquals("TIME_ENTRY_OTHER_CLIENT", code(() -> FeeNoteRules.checkTimeEntry(null, ENTRY, CLIENT, "UNBILLED")));
    }

    @Test void billedNonBillableAndUnknownEntriesAreRefused() {
        for (String st : new String[]{"BILLED", "NON_BILLABLE", "WRITTEN_OFF", null}) {
            HandyFlowException e = assertThrows(HandyFlowException.class, () -> FeeNoteRules.checkTimeEntry(CLIENT, ENTRY, CLIENT, st));
            assertEquals("TIME_ENTRY_NOT_UNBILLED", e.getErrorCode());
            assertEquals(org.springframework.http.HttpStatus.BAD_REQUEST, e.getStatus());
        }
    }

    @Test void theOtherClientIsReportedBeforeTheStatus() {
        assertEquals("TIME_ENTRY_OTHER_CLIENT", code(() -> FeeNoteRules.checkTimeEntry(CLIENT, ENTRY, OTHER, "BILLED")));
    }

    private static String stripped(String path) throws Exception {
        return java.nio.file.Files.readString(java.nio.file.Path.of(path)).replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)//.*$", "");
    }

    @Test void feeNoteBuildingLocksTheTimeItBillsAndUsesTheRule() throws Exception {
        String base = "src/main/java/za/co/handyflow/platform/accountant/";
        String svc = stripped(base + "application/internal/AccountantService.java");
        String gen = svc.substring(svc.indexOf("public FeeNoteResponse generateFeeNote"));
        gen = gen.substring(0, gen.indexOf("feeNoteRepo.save(feeNote);"));
        assertTrue(gen.contains("timeEntryRepo.lockForBilling(tenantId.getValue(), id)"));
        assertTrue(gen.contains("timeEntryRepo.lockUnbilledForBilling(tenantId.getValue(), req.clientId())"));
        assertTrue(gen.contains("FeeNoteRules.checkTimeEntry(req.clientId(), e.getId(), e.getClientId(), e.getStatus());"));
        assertFalse(gen.contains("findByTenantIdAndId"));
        assertFalse(gen.contains("findUnbilledByClient"));
        String repo = stripped(base + "domain/repository/TimeEntryRepository.java");
        assertEquals(2, repo.split("LockModeType.PESSIMISTIC_WRITE", -1).length - 1);
        assertTrue(repo.contains("Optional<TimeEntry> lockForBilling(@Param(\"tenantId\") UUID tenantId, @Param(\"id\") UUID id);"));
        assertTrue(repo.contains("t.tenantId = :tenantId AND t.id = :id"));
        assertTrue(repo.contains("List<TimeEntry> lockUnbilledForBilling("));
    }
}
