package za.co.handyflow.platform.accounting.dto;

import java.util.List;

public record ImportBankTransactionsResponse(
        int imported,
        int skippedDuplicates,
        int failed,
        List<String> errors,
        java.math.BigDecimal newBalance,
        /** Things worth a look that did not stop the import: a statement balance that the books do not agree with. */
        List<String> warnings
) {
    public ImportBankTransactionsResponse(int imported, int skippedDuplicates, int failed, List<String> errors,
                                          java.math.BigDecimal newBalance) {
        this(imported, skippedDuplicates, failed, errors, newBalance, List.of());
    }
}
