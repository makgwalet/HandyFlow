package za.co.handyflow.platform.hr.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.hr.domain.model.BankFileRules;
import za.co.handyflow.platform.hr.domain.model.HrPayrollSettings;
import za.co.handyflow.platform.hr.domain.model.PayrollPaymentRules;
import za.co.handyflow.platform.hr.domain.model.RetentionRules;
import za.co.handyflow.platform.hr.domain.repository.HrPayrollSettingsRepository;
import za.co.handyflow.platform.hr.dto.PayslipDeliveryDtos;
import za.co.handyflow.platform.shared.SettingDefinition;
import za.co.handyflow.platform.shared.SettingDefinition.Choice;
import za.co.handyflow.platform.shared.SettingDefinition.Type;
import za.co.handyflow.platform.shared.SettingsContributor;
import za.co.handyflow.platform.shared.TenantId;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The payroll choices, emailing of payslips and how long leavers are kept. Each stays in its own table, and the two with their own history go on writing it. */
@Component
@RequiredArgsConstructor
class HrSettings implements SettingsContributor {

    /** As PayrollAccess.canReview, without the old rights that end on 31 December 2026: those people go on using the page in HR until then. */
    private static final Set<String> PAYROLL = Set.of("PAYROLL_READ", "PAYROLL_PREPARE", "PAYROLL_APPROVE", "PAYROLL_FINALISE"), RETENTION = Set.of("PAYROLL_READ", "PAYROLL_PREPARE", "PAYROLL_APPROVE", "PAYROLL_FINALISE", "HR_MANAGE");
    private static final String WRITE = "PAYROLL_CONFIGURATION_ADMIN", BRANCH = "hr.bank_file.branch", ACCOUNT = "hr.bank_file.account", CHECK = "hr.bank_file.second_check";

    private final PayrollControlService payroll;
    private final HrPayrollSettingsRepository payrollRows;
    private final PayslipDeliveryService payslips;
    private final RetentionService retention;

    @Override public String module() { return "hr"; }
    @Override public String title() { return "HR and payroll"; }

    @Override
    public List<Group> groups() {
        return List.of(
                new Group("hr.payroll", "", "Payroll", null, List.of(
                        of("hr.payroll.self_approval", Type.YES_NO, "One person may calculate and approve the same pay run", "Off: somebody else has to approve it.", false, PAYROLL),
                        of("hr.payroll.tax_method", Type.CHOICE, "How PAYE is worked out", "Change it at the start of a tax year.", "PERIODIC", PAYROLL).must()
                                .from(new Choice("PERIODIC", "Each period by itself"), new Choice("AVERAGING", "Averaged over the tax year")),
                        of("hr.payroll.eti", Type.YES_NO, "Claim the employment tax incentive", null, false, PAYROLL),
                        of("hr.payroll.sdl_wide_base", Type.YES_NO, "Work SDL on pay plus taxable benefits and travel", "Applies to pay runs calculated from then on.", false, PAYROLL))),
                new Group("hr.bank_file", "", "Bank file", null, List.of(
                        of(CHECK, Type.YES_NO, "A second person checks the bank file", null, false, PAYROLL),
                        of(BRANCH, Type.TEXT, "Branch code of the company's account", "6 digits.", null, PAYROLL).atMost(10),
                        of(ACCOUNT, Type.TEXT, "Account number that pays the salaries", "Up to 11 digits. Once saved, only the last four are shown.", null, PAYROLL).atMost(20).hidden())),
                new Group("hr.payslips", "", "Payslips", null, List.of(
                        of("hr.payslips.email", Type.YES_NO, "Payslips may be emailed", null, false, PAYROLL).withReason())),
                new Group("hr.retention", "", "People who have left", null, List.of(
                        of("hr.retention.years", Type.WHOLE, "Keep their details for", "Empty: nobody is anonymised. Tax records are kept for 5 years.", null, RETENTION)
                                .between(RetentionRules.MIN_YEARS, RetentionRules.MAX_YEARS).in("years").withReason())));
    }

    @Override
    public Map<String, Object> read(TenantId tenant) {
        HrPayrollSettings s = payrollRows.findById(tenant.getValue()).orElseGet(() -> HrPayrollSettings.create(tenant.getValue()));
        Map<String, Object> out = new HashMap<>();
        out.put("hr.payroll.self_approval", s.isAllowSelfApproval()); out.put("hr.payroll.tax_method", s.getTaxMethod()); out.put("hr.payroll.eti", s.isEtiEnabled()); out.put("hr.payroll.sdl_wide_base", s.isSdlWideBase());
        out.put(CHECK, s.isBankFileSecondCheck()); out.put(BRANCH, s.getBankNominatedBranch()); out.put(ACCOUNT, s.getBankNominatedAccount());
        out.put("hr.payslips.email", payslips.settings(tenant).emailEnabled());
        out.put("hr.retention.years", retention.years(tenant));
        return out;
    }

    @Override
    public Map<String, String> check(String group, Map<String, Object> v) {
        if (!group.equals("hr.bank_file")) return Map.of();
        String branch = PayrollPaymentRules.digits((String) v.get(BRANCH)), account = PayrollPaymentRules.digits((String) v.get(ACCOUNT));
        boolean none = (branch == null || branch.isEmpty()) && (account == null || account.isEmpty());
        String problem = none ? null : BankFileRules.nominatedProblem(branch, account);
        return problem == null ? Map.of() : Map.of(problem.contains("branch") ? BRANCH : ACCOUNT, Character.toUpperCase(problem.charAt(0)) + problem.substring(1) + ".");
    }

    @Override
    public void write(Write w) {
        TenantId t = w.tenant();
        switch (w.group()) {
            case "hr.payroll" -> {
                if (w.changed().contains("hr.payroll.self_approval")) payroll.updateSettings(t, w.on("hr.payroll.self_approval"), w.person());
                if (w.changed().contains("hr.payroll.tax_method")) payroll.updateTaxMethod(t, w.text("hr.payroll.tax_method"), w.person());
                if (w.changed().contains("hr.payroll.eti")) payroll.updateEti(t, w.on("hr.payroll.eti"), w.person());
                if (w.changed().contains("hr.payroll.sdl_wide_base")) payroll.updateSdlBase(t, w.on("hr.payroll.sdl_wide_base"), w.person());
            }
            case "hr.bank_file" -> payroll.updateBankFileSettings(t, w.on(CHECK), w.text(BRANCH) == null ? "" : w.text(BRANCH), w.text(ACCOUNT) == null ? "" : w.text(ACCOUNT), w.person());
            case "hr.payslips" -> payslips.save(t, new PayslipDeliveryDtos.SetSettings(w.on("hr.payslips.email"), w.reason()), w.person());
            case "hr.retention" -> retention.set(t, w.whole("hr.retention.years"), w.reason(), w.person());
            default -> throw new IllegalStateException(w.group());
        }
    }

    private static SettingDefinition of(String key, Type type, String label, String help, Object standard, Set<String> read) { return SettingDefinition.of(key, type, label, help, standard, read, WRITE); }
}
