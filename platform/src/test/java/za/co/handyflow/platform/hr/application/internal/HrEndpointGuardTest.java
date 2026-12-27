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
     * Signed-in only, by design: the screens of one's own record, where the person is found from the login and no employee id decides whose data is read,
     * and the two payslip endpoints that decide inside the method whether the person is staff or the payslip's owner. Every endpoint that needs a payroll or
     * HR right declares it in its own {@code @PreAuthorize} (audit section 4 review, 0899), and the next test pins which.
     */
    private static final Set<String> SIGNED_IN_ONLY = Set.of(
            "HrController.getEmployeePayslips", "HrController.downloadPayslip",
            "ProfileController.mine", "ProfileController.addMine", "ProfileController.updateMine", "ProfileController.removeMine",
            "ProfileController.careerMine",
            "TaxCertificateController.mine", "TaxCertificateController.minePdf",
            // My pay and My leave: the person is found from the login and no employee id is taken from the address.
            "HrSelfServiceController.me", "HrSelfServiceController.payslips", "HrSelfServiceController.payslipPdf", "HrSelfServiceController.payslipNotes",
            "HrSelfServiceController.balances", "HrSelfServiceController.requests", "HrSelfServiceController.submit",
            "HrSelfServiceController.cancel");

    private static final String PAYROLL = "T(za.co.handyflow.platform.hr.application.internal.PayrollAccess).";
    private static final String HR = "T(za.co.handyflow.platform.hr.application.internal.HrAccess).";

    /** The right each reviewed endpoint now declares on itself (it was checked inside the method before, with the same rule). */
    private static String expected(String cls, String method) {
        return switch (cls) {
            case "BenefitController" -> method.equals("list") ? PAYROLL + "canReview(authentication)" : PAYROLL + "canPrepare(authentication)";
            case "Emp201Controller" -> PAYROLL + "canFinalise(authentication)";
            case "PayRunPaymentController" -> method.equals("summary") ? PAYROLL + "canReview(authentication)" : PAYROLL + "canFinalise(authentication)";
            case "PayAdjustmentController" -> Set.of("etiFor", "list", "page", "forEmployee", "leaveAdvance", "noticePay", "severance", "corrections").contains(method)
                    ? PAYROLL + "canReview(authentication)" : PAYROLL + "canPrepare(authentication)";
            case "ProfileController" -> HR + (method.equals("list") ? "sensitive" : "seesAll") + "(" + HR + "held(authentication))";
            default -> null;
        };
    }

    @Test
    @DisplayName("The payroll and HR endpoints that used to check inside the method now declare the same right on themselves")
    void reviewedEndpointsDeclareTheirRight() throws IOException {
        List<String> wrong = new ArrayList<>();
        int checked = 0;
        for (String cls : List.of("BenefitController", "Emp201Controller", "PayRunPaymentController", "PayAdjustmentController", "ProfileController")) {
            String src = Files.readString(API.resolve(cls + ".java"));
            Matcher m = ENDPOINT.matcher(src);
            while (m.find()) {
                String method = m.group(3);
                boolean reviewed = switch (cls) {
                    case "ProfileController" -> method.equals("list") || method.equals("careerOf");
                    default -> true;
                };
                if (!reviewed) continue;
                String want = expected(cls, method);
                Matcher pa = Pattern.compile("@PreAuthorize\\(([^\\n]*)\\)").matcher(m.group(2));
                checked++;
                if (!pa.find() || !pa.group(1).equals("\"" + want + "\"")) wrong.add(cls + "." + method);
            }
        }
        assertThat(checked >= 28).as("reviewed endpoints found: " + checked).isTrue();
        assertThat(wrong).isEmpty();
    }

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
