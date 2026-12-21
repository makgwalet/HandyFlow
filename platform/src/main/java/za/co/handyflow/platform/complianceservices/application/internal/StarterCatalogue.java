package za.co.handyflow.platform.complianceservices.application.internal;

import za.co.handyflow.platform.complianceservices.dto.ObligationDtos.ConditionInput;
import za.co.handyflow.platform.complianceservices.dto.ObligationDtos.CreateObligationRequest;
import za.co.handyflow.platform.complianceservices.dto.ObligationDtos.SaveVersionRequest;

import java.util.List;

/**
 * The South African recurring obligations most practices start with. They are added as DRAFTS: a person at the practice checks each date against the
 * current SARS or CIPC calendar and approves it before any deadline is made from it. Pure data, so it can be tested.
 */
final class StarterCatalogue {
    private StarterCatalogue() {}

    static final String NOTE = " Starter text supplied by HandyFlow: check the date against the current official calendar before you approve it.";
    private static final String COMPANIES = "PTY_LTD,LTD,CC,NPC,COOPERATIVE";

    private static ConditionInput vat() { return new ConditionInput("VAT_REGISTERED", "IS_TRUE", null); }
    private static ConditionInput staff() { return new ConditionInput("EMPLOYEE_COUNT", "GTE", "1"); }
    private static ConditionInput entities(String list) { return new ConditionInput("ENTITY_TYPE", "IN", list); }

    private static CreateObligationRequest o(String code, String name, String description, String source, String regulator, String frequency, String rule,
                                             Integer month, Integer day, Integer offsetDays, Integer offsetMonths, String risk, String guidance, ConditionInput... when) {
        return new CreateObligationRequest(code, new SaveVersionRequest(name, description, source, regulator, "ZA", frequency, rule, month, day, offsetDays, offsetMonths,
                null, risk, "CONSULTANT", guidance + NOTE, "Starter set", List.of(when), List.of()));
    }

    static List<CreateObligationRequest> all() {
        return List.of(
            o("VAT201-CAT-A", "VAT201 return, category A (periods end Jan, Mar, May, Jul, Sep, Nov)", "VAT return and payment for vendors on the two-monthly cycle ending in odd months.",
                "Value-Added Tax Act 89 of 1991, section 28", "SARS", "BIMONTHLY", "VAT_CAT_A", null, null, null, null, "HIGH",
                "Assumes eFiling: due the last business day of the month after the period ends (Feb, Apr, Jun, Aug, Oct, Dec). Accept this or category B for each client, not both.", vat()),
            o("VAT201-CAT-B", "VAT201 return, category B (periods end Feb, Apr, Jun, Aug, Oct, Dec)", "VAT return and payment for vendors on the two-monthly cycle ending in even months.",
                "Value-Added Tax Act 89 of 1991, section 28", "SARS", "BIMONTHLY", "VAT_CAT_B", null, null, null, null, "HIGH",
                "Assumes eFiling: due the last business day of the month after the period ends (Jan, Mar, May, Jul, Sep, Nov). Accept this or category A for each client, not both.", vat()),
            o("VAT201-CAT-C", "VAT201 return, category C (monthly)", "VAT return and payment for vendors that file every month.",
                "Value-Added Tax Act 89 of 1991, section 28", "SARS", "MONTHLY", "MONTH_END_BD", null, null, null, null, "HIGH",
                "Assumes eFiling: due the last business day of the month after the period ends. Accept only for clients on the monthly cycle.", vat()),
            o("EMP201", "EMP201 monthly employer declaration", "PAYE, UIF and SDL declaration and payment.",
                "Fourth Schedule to the Income Tax Act 58 of 1962", "SARS", "MONTHLY", "MONTHLY_DAY_BD", null, 7, null, null, "HIGH",
                "Due the 7th of the following month; when that is a weekend or public holiday it falls due on the last business day before it.", staff()),
            o("EMP501-INTERIM", "EMP501 interim reconciliation", "Half-yearly employer reconciliation for March to August.",
                "Fourth Schedule to the Income Tax Act 58 of 1962", "SARS", "ANNUAL", "ANNUAL_FIXED_BD", 10, 31, null, null, "MEDIUM",
                "Usually 31 October. SARS sometimes extends it, so check the notice for the year.", staff()),
            o("EMP501-ANNUAL", "EMP501 annual reconciliation", "Annual employer reconciliation for March to February, with the IRP5 certificates.",
                "Fourth Schedule to the Income Tax Act 58 of 1962", "SARS", "ANNUAL", "ANNUAL_FIXED_BD", 5, 31, null, null, "HIGH",
                "Usually 31 May. SARS sometimes extends it, so check the notice for the year.", staff()),
            o("COIDA-ROE", "COIDA return of earnings", "Annual return of earnings to the Compensation Fund.",
                "Compensation for Occupational Injuries and Diseases Act 130 of 1993", "Compensation Fund", "ANNUAL", "ANNUAL_FIXED_BD", 5, 31, null, null, "MEDIUM",
                "The filing window opens on 1 April; the last day is usually 31 May. The Fund sometimes extends it.", staff()),
            o("ITR14", "ITR14 company income tax return", "Annual income tax return for companies.",
                "Income Tax Act 58 of 1962, section 66", "SARS", "ANNUAL", "ANNUAL_AFTER_FYE", null, null, null, 12, "HIGH",
                "Due within 12 months after the financial year end. Needs the client's financial year end month.", entities(COMPANIES)),
            o("IRP6", "IRP6 provisional tax", "Provisional tax payments: half way through the year and at the year end.",
                "Fourth Schedule to the Income Tax Act 58 of 1962", "SARS", "BIANNUAL", "HALF_YEAR_AND_FYE", null, null, null, null, "HIGH",
                "First payment on the last day of the sixth month of the year of assessment, second on the last day of the year. Needs the financial year end month.",
                entities(COMPANIES + ",SOLE_PROPRIETOR")),
            o("CIPC-AR", "CIPC annual return", "Annual return filed with the Companies and Intellectual Property Commission.",
                "Companies Act 71 of 2008, section 33", "CIPC", "ANNUAL", "ANNIVERSARY_BDAYS", null, null, 30, null, "MEDIUM",
                "Due within 30 business days after each anniversary of incorporation. Needs the client's registration date.", entities("PTY_LTD,LTD,CC,NPC"))
        );
    }
}
