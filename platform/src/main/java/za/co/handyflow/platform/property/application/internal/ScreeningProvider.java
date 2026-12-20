package za.co.handyflow.platform.property.application.internal;

import java.math.BigDecimal;

/**
 * A way to run a credit or reference check (PR-28). Real bureaus (TPN, XDS, Experian, TransUnion) each need a contract and keys, so each
 * one is added as another implementation of this interface. Today only {@link ManualScreeningProvider} exists: staff enter what the bureau said.
 */
public interface ScreeningProvider {
    String key();
    String label();
    /** Runs the check. Only called after the applicant's consent is recorded. */
    Result run(Request request);

    record Request(String applicantName, String idNumber, String email, BigDecimal monthlyIncome, String manualScore, String manualReportRef) {}
    record Result(Integer score, String outcome, String reportRef, String note) {}
}
