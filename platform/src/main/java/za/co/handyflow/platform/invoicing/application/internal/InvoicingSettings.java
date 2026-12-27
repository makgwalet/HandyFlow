package za.co.handyflow.platform.invoicing.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.invoicing.domain.model.InvoiceApprovalRules;
import za.co.handyflow.platform.invoicing.domain.model.ReminderRules;
import za.co.handyflow.platform.invoicing.dto.WriteOffDtos;
import za.co.handyflow.platform.shared.SettingDefinition;
import za.co.handyflow.platform.shared.SettingDefinition.Type;
import za.co.handyflow.platform.shared.SettingsContributor;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Invoicing's settings, each kept in the table it always had. A branch can have its own approval limit and default notes; {@code SettingOverrides} is asked for those. */
@Component
@RequiredArgsConstructor
class InvoicingSettings implements SettingsContributor {

    static final String LIMIT = "invoicing.approval.limit", INVOICE_NOTES = "invoicing.notes.invoice", QUOTE_NOTES = "invoicing.notes.quote";
    private static final Set<String> READ = Set.of("INVOICE_READ");
    private static final String WRITE = "SETTINGS_MANAGE";

    private final InvoiceApprovalService approval;
    private final DocumentDefaultsService notes;
    private final ReminderSettingsService reminders;
    private final SmsReminderService sms;
    private final WriteOffService writeOffs;

    @Override public String module() { return "invoicing"; }
    @Override public String title() { return "Invoicing"; }

    @Override
    public List<Group> groups() {
        return List.of(
                group("approval", "Approval of large invoices", "A draft at or above this total needs somebody else to approve it, which issues it.",
                        of(LIMIT, Type.MONEY, "Approval needed from", "Including VAT. Leave it empty to issue every invoice without approval.", null).between(new BigDecimal("0.01"), InvoiceApprovalRules.MAX_THRESHOLD).perBranch()),
                group("notes", "Default notes", "New invoices and quotes start with these. They can be changed on each document.",
                        of(INVOICE_NOTES, Type.LONG_TEXT, "Notes on new invoices", null, null).atMost(DocumentDefaultsRules.MAX).perBranch(),
                        of(QUOTE_NOTES, Type.LONG_TEXT, "Notes on new quotes", null, null).atMost(DocumentDefaultsRules.MAX).perBranch()),
                group("reminders", "Overdue reminders", "The last reminder is worded as a final notice. To leave one customer out, use \"Stop reminders\" on their invoice.",
                        of("invoicing.reminders.on", Type.YES_NO, "Email customers when an invoice is overdue", null, ReminderRules.Settings.DEFAULT.enabled()),
                        of("invoicing.reminders.days", Type.WHOLE_LIST, "Days after the due date", "For example 1, 3, 7, 14, 30. At most " + ReminderRules.MAX_STEPS + " reminders.", ReminderRules.DEFAULT_LADDER).must().between(1, ReminderRules.MAX_DAYS),
                        of("invoicing.reminders.hour", Type.WHOLE, "Send from", "The hour, " + ReminderRules.MIN_SEND_HOUR + " to " + ReminderRules.MAX_SEND_HOUR + ". Sending stops at " + ReminderRules.LATEST_HOUR + ":00.", ReminderRules.DEFAULT_SEND_HOUR).must()
                                .between(ReminderRules.MIN_SEND_HOUR, ReminderRules.MAX_SEND_HOUR).in("o'clock"),
                        of("invoicing.reminders.weekdays_only", Type.YES_NO, "Weekdays only", null, ReminderRules.Settings.DEFAULT.weekdaysOnly()),
                        of("invoicing.reminders.sms", Type.YES_NO, "Also text overdue reminders", "Each text costs you money with your SMS provider. Landlines are skipped.", false)),
                group("write_offs", "VAT on bad debts", "Decides whether VAT on an invoice that is written off can be claimed back.",
                        of("invoicing.write_offs.payments_basis", Type.YES_NO, "The company accounts for VAT when it is paid (payments basis)", null, false),
                        of("invoicing.write_offs.relief_years", Type.WHOLE, "Time to claim", null, 5).must().between(1, 10).in("years")));
    }

    @Override
    public List<Panel> panels() {
        Set<String> either = Set.of("INVOICE_READ", WRITE);
        return List.of(new Panel("invoicing.vat", "", "VAT", "Changes from a date, with their own history.", "VAT", either),
                new Panel("invoicing.numbering", "", "Invoice, quote and credit note numbers", null, "NUMBERING", either),
                new Panel("invoicing.branches", "", "Branches and number series", null, "BRANCHES", READ),
                new Panel("invoicing.custom_fields", "", "Custom fields on quotes and invoices", null, "CUSTOM_FIELDS", either),
                new Panel("invoicing.sms_log", "", "Latest texts", null, "SMS_LOG", Set.of(WRITE)),
                new Panel("invoicing.export", "", "Export to Xero or Sage", null, "ACCOUNTING_EXPORT", READ),
                new Panel("invoicing.opening_debtors", "", "Opening debtors", null, "OPENING_DEBTORS", Set.of(WRITE)));
    }

    @Override
    public Map<String, Object> read(TenantId tenant) {
        Map<String, Object> out = new HashMap<>();
        out.put(LIMIT, approval.threshold(tenant));
        var n = notes.get(tenant);
        out.put(INVOICE_NOTES, n.invoiceNotes()); out.put(QUOTE_NOTES, n.quoteNotes());
        var r = reminders.get(tenant);
        out.put("invoicing.reminders.on", r.enabled()); out.put("invoicing.reminders.days", r.ladder()); out.put("invoicing.reminders.hour", r.sendHour()); out.put("invoicing.reminders.weekdays_only", r.weekdaysOnly());
        out.put("invoicing.reminders.sms", sms.enabled(tenant));
        var w = writeOffs.settings(tenant);
        out.put("invoicing.write_offs.payments_basis", w.vatPaymentsBasis()); out.put("invoicing.write_offs.relief_years", w.reliefYears());
        return out;
    }

    @Override
    public Map<String, String> check(String group, Map<String, Object> v) {
        if (!group.equals("invoicing.reminders")) return Map.of();
        @SuppressWarnings("unchecked") String problem = ReminderRules.ladderProblem((List<Integer>) v.get("invoicing.reminders.days"));
        return problem == null ? Map.of() : Map.of("invoicing.reminders.days", problem);
    }

    @Override
    public void write(Write w) {
        switch (w.group()) {
            case "invoicing.approval" -> approval.setThreshold(w.tenant(), w.decimal(LIMIT), w.person());
            case "invoicing.notes" -> notes.save(w.tenant(), w.text(INVOICE_NOTES), w.text(QUOTE_NOTES), w.person());
            case "invoicing.reminders" -> {
                if (w.changed().contains("invoicing.reminders.sms")) sms.save(w.tenant(), w.on("invoicing.reminders.sms"));
                if (w.changed().size() > 1 || !w.changed().contains("invoicing.reminders.sms"))
                    reminders.save(w.tenant(), w.on("invoicing.reminders.on"), w.list("invoicing.reminders.days"), w.whole("invoicing.reminders.hour"), w.on("invoicing.reminders.weekdays_only"), w.person());
            }
            case "invoicing.write_offs" -> writeOffs.setSettings(w.tenant(), new WriteOffDtos.SettingsBody(w.on("invoicing.write_offs.payments_basis"), w.whole("invoicing.write_offs.relief_years")), w.person());
            default -> throw new IllegalStateException(w.group());
        }
    }

    private static Group group(String key, String title, String help, SettingDefinition... settings) { return new Group("invoicing." + key, "", title, help, List.of(settings)); }

    private static SettingDefinition of(String key, Type type, String label, String help, Object standard) { return SettingDefinition.of(key, type, label, help, standard, READ, WRITE); }
}
