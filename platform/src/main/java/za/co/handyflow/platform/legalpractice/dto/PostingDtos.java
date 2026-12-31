package za.co.handyflow.platform.legalpractice.dto;

import jakarta.validation.constraints.NotNull;

import java.util.List;
import java.util.UUID;

/** How a firm's ledger follows its invoices. */
public final class PostingDtos {
    private PostingDtos() {}

    /** {@code label}: the bank, the name and the last digits. {@code linked}: it has a ledger account, so money can be posted to it. */
    public record BankOption(UUID id, String label, boolean linked) {}

    /**
     * @param rule            OLD (not chosen yet), ISSUE or NONE
     * @param accounting      the firm has Accounting; without it nothing is posted and no bank account is asked for
     * @param waiting         entries that should be in the ledger and are not
     * @param toCorrect       invoices that were paid under the old rule and whose income is wrong in the ledger
     */
    public record Posting(String rule, boolean accounting, UUID businessBankAccountId, List<BankOption> bankAccounts, long waiting, long toCorrect) {}

    public record ChangePosting(@NotNull String rule, UUID businessBankAccountId) {}
}
