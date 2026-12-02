package za.co.handyflow.platform.recruitmentagency.domain.model;

import org.springframework.http.HttpStatus;
import za.co.handyflow.platform.shared.HandyFlowException;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** When a credit note may be issued against an invoice, and how its VAT is worked out. Pure rules. */
public final class RecAgencyCreditNoteRules {

    private RecAgencyCreditNoteRules() {}

    public static void check(BigDecimal invoiceTotal, BigDecimal alreadyCredited, BigDecimal requested, String reason) {
        if (requested == null || requested.signum() <= 0) {
            throw new HandyFlowException("The credit amount must be more than zero", HttpStatus.BAD_REQUEST, "INVALID_AMOUNT");
        }
        if (reason == null || reason.isBlank()) {
            throw new HandyFlowException("Say why the credit note is being issued", HttpStatus.BAD_REQUEST, "REASON_REQUIRED");
        }
        BigDecimal creditable = invoiceTotal.subtract(alreadyCredited);
        if (creditable.signum() <= 0) {
            throw new HandyFlowException("This invoice has already been credited in full", HttpStatus.CONFLICT, "ALREADY_CREDITED");
        }
        if (requested.compareTo(creditable) > 0) {
            throw new HandyFlowException("The credit is more than what is left to credit on this invoice (" + creditable.toPlainString() + ")",
                    HttpStatus.CONFLICT, "OVER_CREDIT");
        }
    }

    /** The VAT inside a credit of the given total, in the same proportion as on the invoice. */
    public static BigDecimal vatPortion(BigDecimal credit, BigDecimal invoiceVat, BigDecimal invoiceTotal) {
        if (invoiceVat == null || invoiceVat.signum() == 0 || invoiceTotal == null || invoiceTotal.signum() == 0) return BigDecimal.ZERO.setScale(2);
        return credit.multiply(invoiceVat).divide(invoiceTotal, 2, RoundingMode.HALF_UP);
    }
}
