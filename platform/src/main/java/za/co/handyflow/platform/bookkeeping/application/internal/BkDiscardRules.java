package za.co.handyflow.platform.bookkeeping.application.internal;

/** Pure rules for discarding (deleting) a draft journal. Posted journals are never deleted; they are reversed. */
public final class BkDiscardRules {
    private BkDiscardRules() {}

    public static String problem(String status, int linkedBankLines) {
        if (!"DRAFT".equals(status)) return "Only a draft journal can be deleted. A posted journal is reversed instead, so the record stays.";
        if (linkedBankLines > 0) return "A bank line is matched to this draft. Unmatch the bank line first.";
        return null;
    }
}
