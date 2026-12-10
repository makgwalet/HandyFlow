package za.co.handyflow.platform.auditpractice.application.internal;

import java.util.List;

/**
 * Generic starting points for a firm's methodology library. They arrive as unpublished drafts, are written in plain terms, and are not
 * a statement of conformity with any standard or the work of a qualified reviewer. The firm adapts them and its own approval step
 * publishes them. Pure data, so tested without Spring or a database.
 */
public final class MethodologyStarters {

    private MethodologyStarters() {}

    public static final String NOTICE = "Starter draft supplied with the platform. Nobody qualified has reviewed it for your firm, and it is not a statement that following it meets any auditing standard. Change it to suit your firm and your engagements before it is published.";

    public record Proc(String title, String objective, String assertion, String testType) {}
    public record Starter(String kind, String name, String description, List<Proc> procedures, String body) {}

    private static Proc p(String title, String objective, String assertion, String testType) { return new Proc(title, objective, assertion, testType); }

    public static final List<Starter> ALL = List.of(
        new Starter("PROGRAMME", "Starter: Cash and bank", NOTICE, List.of(
            p("Agree the bank reconciliation to the ledger and the statement", "Check the reconciliation starts from the ledger and the bank statement balances.", "ACCURACY", "RECALCULATION"),
            p("Obtain bank confirmations", "Get the bank's own record of balances and facilities at the year end.", "EXISTENCE", "CONFIRMATION"),
            p("Inspect reconciling items", "Trace outstanding items to clearing after the year end.", "COMPLETENESS", "INSPECTION"),
            p("Review transfers around the year end", "Look for transfers that make balances look different at the date.", "CUT_OFF", "INSPECTION"),
            p("Check disclosure of restricted or pledged balances", "Make sure restrictions are shown.", "PRESENTATION", "INQUIRY")), null),
        new Starter("PROGRAMME", "Starter: Trade receivables", NOTICE, List.of(
            p("Agree the debtors listing to the ledger", "Check the listing adds up and agrees to the ledger.", "ACCURACY", "RECALCULATION"),
            p("Send confirmations for selected balances", "Ask customers to confirm what they owe.", "EXISTENCE", "CONFIRMATION"),
            p("Inspect receipts after the year end", "Look for payments received that support the balance.", "VALUATION", "INSPECTION"),
            p("Test the ageing", "Check the ageing is built from invoice dates.", "ACCURACY", "RECALCULATION"),
            p("Assess the allowance for doubtful debts", "Challenge how the allowance is worked out.", "VALUATION", "ANALYTICAL"),
            p("Test sales cut-off", "Check invoices either side of the year end are in the right period.", "CUT_OFF", "INSPECTION")), null),
        new Starter("PROGRAMME", "Starter: Inventory", NOTICE, List.of(
            p("Attend the count", "Observe the count and note how it is controlled.", "EXISTENCE", "OBSERVATION"),
            p("Test count sheets to the final listing", "Trace test counts to the listing and back.", "COMPLETENESS", "INSPECTION"),
            p("Test costing of a sample of items", "Agree cost to supplier invoices or production records.", "VALUATION", "INSPECTION"),
            p("Review net realisable value", "Compare cost with later selling prices for slow or damaged stock.", "VALUATION", "ANALYTICAL"),
            p("Test purchases and sales cut-off", "Check the last receipts and dispatches before the count.", "CUT_OFF", "INSPECTION")), null),
        new Starter("PROGRAMME", "Starter: Trade payables and accruals", NOTICE, List.of(
            p("Agree the creditors listing to the ledger", "Check the listing adds up and agrees to the ledger.", "ACCURACY", "RECALCULATION"),
            p("Reconcile a sample of supplier statements", "Compare supplier statements with the ledger and explain differences.", "COMPLETENESS", "INSPECTION"),
            p("Search for unrecorded liabilities", "Look at payments and invoices after the year end.", "COMPLETENESS", "INSPECTION"),
            p("Test purchases cut-off", "Check goods and services received either side of the year end.", "CUT_OFF", "INSPECTION"),
            p("Review accruals", "Challenge how each accrual was estimated.", "VALUATION", "ANALYTICAL")), null),
        new Starter("PROGRAMME", "Starter: Revenue", NOTICE, List.of(
            p("Understand how revenue is recognised", "Record the policy and how it is applied.", "OCCURRENCE", "INQUIRY"),
            p("Test a sample of sales to orders, delivery and invoices", "Follow each sale through its documents.", "OCCURRENCE", "INSPECTION"),
            p("Compare revenue with expectations", "Build an expectation from volumes and prices and explain differences.", "COMPLETENESS", "ANALYTICAL"),
            p("Test cut-off at the year end", "Check sales and credit notes either side of the date.", "CUT_OFF", "INSPECTION"),
            p("Review manual journals to revenue", "Look at unusual entries near the year end.", "OCCURRENCE", "INSPECTION")), null),
        new Starter("PROGRAMME", "Starter: Payroll", NOTICE, List.of(
            p("Reconcile payroll to the ledger", "Agree the payroll summary to the ledger and returns.", "ACCURACY", "RECALCULATION"),
            p("Test a sample of employees to contracts and approved rates", "Check pay is based on approved terms.", "OCCURRENCE", "INSPECTION"),
            p("Check payments to employees on the records", "Look for payments to people not on the employee list.", "OCCURRENCE", "INSPECTION"),
            p("Test leave and bonus accruals", "Recalculate the year-end provisions.", "VALUATION", "RECALCULATION"),
            p("Check statutory payments and returns", "Agree amounts withheld and paid over.", "COMPLETENESS", "INSPECTION")), null),
        new Starter("PROGRAMME", "Starter: Property, plant and equipment", NOTICE, List.of(
            p("Agree the asset register to the ledger", "Check the register adds up and agrees to the ledger.", "ACCURACY", "RECALCULATION"),
            p("Test additions to invoices and approvals", "Check additions are real and capital in nature.", "OCCURRENCE", "INSPECTION"),
            p("Inspect a sample of assets", "See that assets on the register exist and are in use.", "EXISTENCE", "INSPECTION"),
            p("Recalculate depreciation", "Check rates and useful lives against the policy.", "VALUATION", "RECALCULATION"),
            p("Test disposals", "Check proceeds, removal from the register and the gain or loss.", "COMPLETENESS", "INSPECTION"),
            p("Consider indicators of impairment", "Ask whether any asset may be worth less than its carrying amount.", "VALUATION", "INQUIRY")), null),
        new Starter("WORKPAPER", "Starter: Planning memorandum", NOTICE, List.of(),
            NOTICE + "\n\nClient and period:\n\nBackground to the business:\n\nChanges since last year:\n\nKey risks identified (and where each is dealt with):\n\nMateriality and how it was set:\n\nTeam, timing and key dates:\n\nInformation still needed from the client:\n\nPrepared by / date:\nReviewed by / date:"),
        new Starter("WORKPAPER", "Starter: Walkthrough record", NOTICE, List.of(),
            NOTICE + "\n\nProcess walked through:\n\nWho was asked and when:\n\nDocuments seen:\n\nSteps in the process, in order:\n\nControls noted at each step:\n\nWeaknesses noted:\n\nConclusion on whether the process is understood:\n\nPrepared by / date:\nReviewed by / date:"),
        new Starter("WORKPAPER", "Starter: Control test record", NOTICE, List.of(),
            NOTICE + "\n\nControl tested:\n\nWhat the control is meant to prevent or detect:\n\nPopulation and how the sample was chosen:\n\nItems tested (reference, date, result):\n\nExceptions and what was done about them:\n\nConclusion:\n\nPrepared by / date:\nReviewed by / date:"),
        new Starter("WORKPAPER", "Starter: Completion memorandum", NOTICE, List.of(),
            NOTICE + "\n\nOutstanding matters at the end of the audit:\n\nUncorrected misstatements and their effect:\n\nEvents after the year end considered:\n\nGoing concern considered:\n\nMatters for those charged with governance:\n\nConclusion and proposed report:\n\nPrepared by / date:\nReviewed by / date:")
    );

    /** Reports problems with the bundled content itself, so a typo cannot ship. */
    public static String selfCheck() {
        java.util.Set<String> names = new java.util.HashSet<>();
        for (Starter s : ALL) {
            if (!names.add((s.kind() + "|" + s.name()).toLowerCase())) return "Duplicate starter " + s.name();
            if (MethodologyRules.kindProblem(s.kind()) != null) return "Bad kind on " + s.name();
            if (s.name().length() > 200) return "Name too long: " + s.name();
            if ("PROGRAMME".equals(s.kind()) && s.procedures().isEmpty()) return "No procedures in " + s.name();
            if ("WORKPAPER".equals(s.kind()) && MethodologyRules.bodyProblem(s.body()) != null) return "No text in " + s.name();
            for (Proc x : s.procedures()) {
                String bad = MethodologyRules.procedureProblem(x.title(), x.assertion(), x.testType());
                if (bad != null) return s.name() + ": " + bad;
            }
        }
        return null;
    }
}
