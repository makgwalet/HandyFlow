package za.co.handyflow.platform.security.application.internal;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** The rule is tested on its own; this checks the three override paths still use it, before anything is changed or written. */
class OverrideReasonWiringTest {

    private static String src(String name) throws IOException {
        return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/security/application/internal/" + name));
    }

    private static String method(String s, String signature) {
        int a = s.indexOf(signature);
        assertTrue(a > 0, signature);
        return s.substring(a, s.indexOf("\n    }\n", a));
    }

    @Test void dismissNoShowChecksTheReasonFirst() throws IOException {
        String m = method(src("ShiftService.java"), "public ShiftResponse dismissNoShow");
        assertTrue(m.indexOf("OverrideReasonRules.require(") > 0);
        assertTrue(m.indexOf("OverrideReasonRules.require(") < m.indexOf("shift.dismissNoShow("));
        assertFalse(m.contains("req.reason()") && m.indexOf("req.reason()") > m.indexOf("shift.dismissNoShow("), "the audit keeps the trimmed reason");
    }

    @Test void closeOvertimeChecksTheReasonBeforeClosing() throws IOException {
        String m = method(src("ShiftService.java"), "public ShiftResponse forceCloseOvertime");
        assertTrue(m.indexOf("OverrideReasonRules.require(") > 0);
        assertTrue(m.indexOf("OverrideReasonRules.require(") < m.indexOf("shift.closeOvertime("));
        assertEquals(1, m.split("req\\.reason\\(\\)", -1).length - 1, "only the one read, which is checked");
    }

    @Test void forceClosingASessionChecksTheReason() throws IOException {
        String m = method(src("DeviceSessionService.java"), "public DeviceSessionResponse forceCloseSession");
        assertTrue(m.contains("session.forceClose(supervisorId, OverrideReasonRules.require(reason,"));
    }

    @Test void pullingAGuardIsNotAnOverrideAndKeepsItsOwnRule() throws IOException {
        assertFalse(method(src("ShiftService.java"), "public ShiftResponse pullFromSite").contains("OverrideReasonRules"));
    }
}
