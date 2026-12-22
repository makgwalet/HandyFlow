package za.co.handyflow.platform.hr.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Every HR endpoint must carry a permission check, and the endpoints that only ask for a signed-in user are a short, named list.
 * A new open endpoint fails this test until someone adds it here on purpose, with a reason.
 */
class HrEndpointGuardTest {

    private static final Path API = Path.of("src/main/java/za/co/handyflow/platform/hr/api");

    private static final Pattern ENDPOINT = Pattern.compile(
            "\\n(\\s*@(?:Get|Post|Put|Patch|Delete)Mapping[^\\n]*)\\n((?:\\s*(?://[^\\n]*|@[^\\n]*)\\n)*?)\\s*public [^\\n]*?(\\w+)\\(");

    /**
     * Signed-in only, by design. The first group is checked inside the method on who the person is ("mine" screens and payslips of one's own).
     * The rest rely on the service to check the person; reviewing these one by one is on the audit list (section 4).
     */
    private static final Set<String> SIGNED_IN_ONLY = Set.of(
            "HrController.getEmployeePayslips", "HrController.downloadPayslip",
            "ProfileController.mine", "ProfileController.addMine", "ProfileController.updateMine", "ProfileController.removeMine",
            "ProfileController.careerMine", "ProfileController.list", "ProfileController.careerOf",
            "TaxCertificateController.mine", "TaxCertificateController.minePdf",
            "BenefitController.list", "BenefitController.add", "BenefitController.end",
            "Emp201Controller.submit", "Emp201Controller.pay",
            "PayAdjustmentController.etiFor", "PayAdjustmentController.etiUpdate", "PayAdjustmentController.list",
            "PayAdjustmentController.forEmployee", "PayAdjustmentController.add", "PayAdjustmentController.leaveAdvance",
            "PayAdjustmentController.recoverLeaveAdvance", "PayAdjustmentController.noticePay", "PayAdjustmentController.enterNoticePay",
            "PayAdjustmentController.severance", "PayAdjustmentController.enterSeverance", "PayAdjustmentController.corrections",
            "PayAdjustmentController.correct", "PayAdjustmentController.cancel",
            "PayRunPaymentController.summary", "PayRunPaymentController.makeUp", "PayRunPaymentController.file",
            "PayRunPaymentController.confirmPaid", "PayRunPaymentController.previewReturns", "PayRunPaymentController.applyReturns",
            "PayRunPaymentController.markReturned",
            // My pay and My leave: the person is found from the login and no employee id is taken from the address.
            "HrSelfServiceController.me", "HrSelfServiceController.payslips", "HrSelfServiceController.payslipPdf",
            "HrSelfServiceController.balances", "HrSelfServiceController.requests", "HrSelfServiceController.submit",
            "HrSelfServiceController.cancel");

    @Test
    @DisplayName("Every HR endpoint has a permission check, and only the named ones accept any signed-in person")
    void everyEndpointIsGuarded() throws IOException {
        List<String> unguarded = new ArrayList<>();
        Set<String> signedIn = new TreeSet<>();
        int endpoints = 0;
        try (Stream<Path> files = Files.list(API)) {
            for (Path f : files.filter(p -> p.getFileName().toString().endsWith("Controller.java")).sorted().toList()) {
                String src = Files.readString(f);
                String cls = f.getFileName().toString().replace(".java", "");
                boolean classGuard = Pattern.compile("@PreAuthorize\\([^\\n]*\\)[^{]*?public class", Pattern.DOTALL).matcher(src).find();
                Matcher m = ENDPOINT.matcher(src);
                while (m.find()) {
                    endpoints++;
                    String name = cls + "." + m.group(3);
                    Matcher pa = Pattern.compile("@PreAuthorize\\(([^\\n]*)\\)").matcher(m.group(2));
                    if (!pa.find()) { if (!classGuard) unguarded.add(name); }
                    else if (pa.group(1).contains("isAuthenticated()")) signedIn.add(name);
                }
            }
        }
        assertThat(endpoints > 250).isTrue();
        assertThat(unguarded).isEmpty();
        assertThat(new TreeSet<>(SIGNED_IN_ONLY).equals(signedIn)).as("signed-in-only endpoints: " + signedIn).isTrue();
    }

    @Test
    @DisplayName("No HR endpoint is opened by the general USER_READ or USER_UPDATE rights")
    void noEndpointAcceptsTheGeneralUserRights() throws IOException {
        List<String> offenders = new ArrayList<>();
        try (Stream<Path> files = Files.list(API)) {
            for (Path f : files.filter(p -> p.getFileName().toString().endsWith(".java")).sorted().toList()) {
                for (String line : Files.readAllLines(f)) {
                    String code = line.strip();
                    if (!code.startsWith("//") && !code.startsWith("*") && (code.contains("'USER_READ'") || code.contains("'USER_UPDATE'")))
                        offenders.add(f.getFileName() + ": " + line.trim());
                }
            }
        }
        assertThat(offenders).isEmpty();
    }
}
