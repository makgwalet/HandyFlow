package za.co.handyflow.platform.bookkeeping.application.internal;

import za.co.handyflow.platform.bookkeeping.application.internal.BkChartRules.Row;

import java.util.List;
import java.util.Optional;

/**
 * Starter accounts by kind of business, added on top of the standard chart (codes avoid the standard ones, so nothing clashes). These are generic starting
 * points assembled for this build, not reviewed by an accountant, and carry no tax or AFS mapping. A practice edits the chart for the client afterwards.
 */
public final class BkChartTemplates {
    private BkChartTemplates() {}

    public record Template(String id, String name, List<Row> rows) {}

    private static Row a(String c, String n) { return new Row(c, n, "ASSET", "CURRENT_ASSET"); }
    private static Row fa(String c, String n) { return new Row(c, n, "ASSET", "NON_CURRENT_ASSET"); }
    private static Row l(String c, String n) { return new Row(c, n, "LIABILITY", "CURRENT_LIABILITY"); }
    private static Row ll(String c, String n) { return new Row(c, n, "LIABILITY", "NON_CURRENT_LIABILITY"); }
    private static Row eq(String c, String n) { return new Row(c, n, "EQUITY", "EQUITY"); }
    private static Row r(String c, String n) { return new Row(c, n, "REVENUE", "OPERATING_REVENUE"); }
    private static Row cos(String c, String n) { return new Row(c, n, "EXPENSE", "COST_OF_SALES"); }
    private static Row x(String c, String n) { return new Row(c, n, "EXPENSE", "OPERATING_EXPENSE"); }

    public static final List<Template> ALL = List.of(
            new Template("SERVICES", "Services and consulting", List.of(a("1110", "Prepaid Expenses"), r("4010", "Professional Fees"), r("4020", "Consulting Income"),
                    x("6310", "Accounting Fees"), x("6320", "Telephone and Internet"), x("6330", "Insurance"), x("6340", "Travel and Accommodation"),
                    x("6350", "Motor Vehicle Expenses"), x("6360", "Software and Subscriptions"), x("6370", "Marketing and Advertising"), x("6380", "Subcontractors"))),
            new Template("RETAIL", "Retail and trading", List.of(r("4010", "Sales - Shop"), r("4020", "Sales - Online"), r("4030", "Sales Returns and Discounts"),
                    cos("5010", "Purchases"), cos("5020", "Freight and Duties"), cos("5030", "Stock Adjustments and Shrinkage"), x("6410", "Packaging"),
                    x("6420", "Card and Payment Fees"), x("6430", "Marketing and Advertising"), x("6440", "Electricity and Water"), x("6450", "Security"), x("6460", "Delivery Costs"))),
            new Template("CONSTRUCTION", "Construction and contracting", List.of(a("1130", "Retentions Receivable"), a("1140", "Work in Progress"), fa("1510", "Plant and Equipment"),
                    fa("1520", "Motor Vehicles"), l("2110", "Retentions Payable"), l("2120", "Payments Received in Advance"), r("4010", "Contract Income"), r("4020", "Variations Income"),
                    cos("5010", "Materials"), cos("5020", "Subcontractors"), cos("5030", "Direct Labour"), cos("5040", "Plant Hire"), x("6510", "Site Costs"),
                    x("6520", "Contract Works Insurance"), x("6530", "Fuel"))),
            new Template("PROPERTY", "Property and rentals", List.of(fa("1540", "Investment Property"), l("2130", "Tenant Deposits Held"), ll("2210", "Bond Loans"), r("4010", "Rental Income"),
                    r("4020", "Recoveries from Tenants"), x("6610", "Rates and Taxes"), x("6620", "Repairs and Maintenance"), x("6630", "Levies"), x("6640", "Insurance"),
                    x("6650", "Letting Commission"), x("6660", "Garden and Cleaning"), x("6670", "Interest on Bond"))),
            new Template("NPO", "Non-profit organisation", List.of(a("1170", "Grants Receivable"), l("2140", "Grants Received in Advance"), eq("3200", "Accumulated Funds"), eq("3210", "Restricted Funds"),
                    r("4010", "Donations"), r("4020", "Grants"), r("4030", "Membership Fees"), r("4040", "Fundraising Income"), x("6710", "Programme Costs"), x("6720", "Fundraising Costs"),
                    x("6730", "Independent Review or Audit Fees"), x("6740", "Volunteer Expenses"))));

    public static Optional<Template> find(String id) { return ALL.stream().filter(t -> t.id().equalsIgnoreCase(id == null ? "" : id.trim())).findFirst(); }
}
