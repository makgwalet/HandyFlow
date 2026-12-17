package za.co.handyflow.platform.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.security.application.internal.SecurityRoleTemplates;

/**
 * Round one of the Security permission split (V1361, docs/security/SECURITY-PERMISSION-SPLIT-PROPOSAL-2026-12-17.md).
 * Fixes the exact route-to-permission table for the 104 routes that moved, and that no other route asks for the ten new permissions.
 * Reads controller source, so it needs no Spring context and no database. Run from the platform folder.
 */
class SecurityPermissionSplitRound1Test {

    private static final Path API = Path.of("src/main/java/za/co/handyflow/platform/security/api");

    private static final Set<String> NEW_PERMISSIONS = Set.of(
            "SECURITY_ATTENDANCE_OVERRIDE", "SECURITY_ROSTER_MANAGE", "SECURITY_INCIDENT_MANAGE", "SECURITY_INCIDENT_CLOSE",
            "SECURITY_CONTROL_ROOM", "SECURITY_PATROL_MANAGE", "SECURITY_SITE_MANAGE", "SECURITY_BILLING_MANAGE",
            "SECURITY_CLIENT_PORTAL_MANAGE", "SECURITY_ARMOURY_ADMIN");

    /** Controller.method = the one permission that route asks for. */
    private static final List<String> MOVED = List.of(
            "ArmouryController.decommission=SECURITY_ARMOURY_ADMIN",
            "ArmouryController.recordSapsCase=SECURITY_ARMOURY_ADMIN",
            "ArmouryController.recordService=SECURITY_ARMOURY_ADMIN",
            "ArmouryController.register=SECURITY_ARMOURY_ADMIN",
            "ArmouryController.reportLost=SECURITY_ARMOURY_ADMIN",
            "ArmouryController.updateLicense=SECURITY_ARMOURY_ADMIN",
            "BillingPreviewController.preview=SECURITY_BILLING_MANAGE",
            "BranchController.createBranch=SECURITY_SITE_MANAGE",
            "BranchController.deactivateBranch=SECURITY_SITE_MANAGE",
            "BranchController.updateBranch=SECURITY_SITE_MANAGE",
            "CheckpointAdminController.update=SECURITY_PATROL_MANAGE",
            "CompanyZoneController.change=SECURITY_SITE_MANAGE",
            "CompanyZoneController.preview=SECURITY_SITE_MANAGE",
            "ControlRoomController.dispatch=SECURITY_CONTROL_ROOM",
            "ControlRoomController.ingest=SECURITY_CONTROL_ROOM",
            "ControlRoomController.markFalseAlarm=SECURITY_CONTROL_ROOM",
            "ControlRoomController.recordArrival=SECURITY_CONTROL_ROOM",
            "ControlRoomController.resolveDispatch=SECURITY_CONTROL_ROOM",
            "ControlRoomController.triage=SECURITY_CONTROL_ROOM",
            "ControlRoomController.triggerDuress=SECURITY_CONTROL_ROOM",
            "CoverageController.addPost=SECURITY_ROSTER_MANAGE",
            "CoverageController.removePost=SECURITY_ROSTER_MANAGE",
            "DeviceSessionController.checkoutResource=SECURITY_ATTENDANCE_OVERRIDE",
            "DeviceSessionController.closeSession=SECURITY_ATTENDANCE_OVERRIDE",
            "DeviceSessionController.forceCloseSession=SECURITY_ATTENDANCE_OVERRIDE",
            "DeviceSessionController.openSession=SECURITY_ATTENDANCE_OVERRIDE",
            "DeviceSessionController.recordLocationPing=SECURITY_ATTENDANCE_OVERRIDE",
            "DeviceSessionController.returnResource=SECURITY_ATTENDANCE_OVERRIDE",
            "IncidentController.acknowledge=SECURITY_INCIDENT_MANAGE",
            "IncidentController.assign=SECURITY_INCIDENT_MANAGE",
            "IncidentController.attach=SECURITY_INCIDENT_MANAGE",
            "IncidentController.createIncident=SECURITY_INCIDENT_MANAGE",
            "IncidentController.escalate=SECURITY_INCIDENT_MANAGE",
            "IncidentController.note=SECURITY_INCIDENT_MANAGE",
            "IncidentController.removeFile=SECURITY_INCIDENT_MANAGE",
            "IncidentController.reopen=SECURITY_INCIDENT_CLOSE",
            "IncidentController.resolve=SECURITY_INCIDENT_CLOSE",
            "InvoiceDraftController.approve=SECURITY_BILLING_MANAGE",
            "InvoiceDraftController.create=SECURITY_BILLING_MANAGE",
            "InvoiceDraftController.get=SECURITY_BILLING_MANAGE",
            "InvoiceDraftController.list=SECURITY_BILLING_MANAGE",
            "InvoiceDraftController.listAll=SECURITY_BILLING_MANAGE",
            "InvoiceDraftController.voidDraft=SECURITY_BILLING_MANAGE",
            "MonthlyPackEmailController.add=SECURITY_CLIENT_PORTAL_MANAGE",
            "MonthlyPackEmailController.contact=SECURITY_CLIENT_PORTAL_MANAGE",
            "MonthlyPackEmailController.list=SECURITY_CLIENT_PORTAL_MANAGE",
            "MonthlyPackEmailController.remove=SECURITY_CLIENT_PORTAL_MANAGE",
            "MonthlyPackEmailController.send=SECURITY_CLIENT_PORTAL_MANAGE",
            "MonthlyPackEmailController.setContact=SECURITY_CLIENT_PORTAL_MANAGE",
            "OccurrenceBookController.sign=SECURITY_INCIDENT_MANAGE",
            "OccurrenceBookController.supervisorEntry=SECURITY_INCIDENT_MANAGE",
            "PatrolController.acknowledge=SECURITY_PATROL_MANAGE",
            "PatrolRouteController.addCheckpointToRoute=SECURITY_PATROL_MANAGE",
            "PatrolRouteController.createRoute=SECURITY_PATROL_MANAGE",
            "PostOrderController.addAttachment=SECURITY_SITE_MANAGE",
            "PostOrderController.createContact=SECURITY_SITE_MANAGE",
            "PostOrderController.createDraft=SECURITY_SITE_MANAGE",
            "PostOrderController.createPost=SECURITY_SITE_MANAGE",
            "PostOrderController.deactivateContact=SECURITY_SITE_MANAGE",
            "PostOrderController.deactivatePost=SECURITY_SITE_MANAGE",
            "PostOrderController.publish=SECURITY_SITE_MANAGE",
            "PostOrderController.updateContact=SECURITY_SITE_MANAGE",
            "PostOrderController.updateDraft=SECURITY_SITE_MANAGE",
            "PostOrderController.updatePost=SECURITY_SITE_MANAGE",
            "RegionController.assign=SECURITY_SITE_MANAGE",
            "RegionController.create=SECURITY_SITE_MANAGE",
            "RegionController.delete=SECURITY_SITE_MANAGE",
            "RegionController.update=SECURITY_SITE_MANAGE",
            "RotationController.assignGuard=SECURITY_ROSTER_MANAGE",
            "RotationController.createPattern=SECURITY_ROSTER_MANAGE",
            "RotationController.deactivatePattern=SECURITY_ROSTER_MANAGE",
            "RotationController.endAssignment=SECURITY_ROSTER_MANAGE",
            "RotationController.generateSchedule=SECURITY_ROSTER_MANAGE",
            "RotationController.updatePattern=SECURITY_ROSTER_MANAGE",
            "SecurityClientPortalController.disablePortal=SECURITY_CLIENT_PORTAL_MANAGE",
            "SecurityClientPortalController.generateToken=SECURITY_CLIENT_PORTAL_MANAGE",
            "SecurityClientPortalController.portalStatus=SECURITY_CLIENT_PORTAL_MANAGE",
            "SecurityClientPortalController.sendPortalLink=SECURITY_CLIENT_PORTAL_MANAGE",
            "ShiftController.cancelShift=SECURITY_ROSTER_MANAGE",
            "ShiftController.closeOvertime=SECURITY_ATTENDANCE_OVERRIDE",
            "ShiftController.completeShift=SECURITY_ROSTER_MANAGE",
            "ShiftController.createShift=SECURITY_ROSTER_MANAGE",
            "ShiftController.dismissNoShow=SECURITY_ATTENDANCE_OVERRIDE",
            "ShiftController.pullFromSite=SECURITY_ROSTER_MANAGE",
            "ShiftController.startShift=SECURITY_ROSTER_MANAGE",
            "ShiftController.updateShift=SECURITY_ROSTER_MANAGE",
            "ShiftSwapController.approveSwap=SECURITY_ROSTER_MANAGE",
            "ShiftSwapController.rejectSwap=SECURITY_ROSTER_MANAGE",
            "SiteController.addCheckpoint=SECURITY_SITE_MANAGE",
            "SiteController.assignBranch=SECURITY_SITE_MANAGE",
            "SiteController.createSite=SECURITY_SITE_MANAGE",
            "SiteController.getCheckpointQrImage=SECURITY_SITE_MANAGE",
            "SiteController.getCheckpointQrPayload=SECURITY_SITE_MANAGE",
            "SiteController.getCheckpointQrPdf=SECURITY_SITE_MANAGE",
            "SiteController.getSiteQrSheet=SECURITY_SITE_MANAGE",
            "SiteController.regenerateCheckpointQr=SECURITY_SITE_MANAGE",
            "SiteController.setClockInWindow=SECURITY_SITE_MANAGE",
            "SiteController.setQrEnforcement=SECURITY_SITE_MANAGE",
            "SiteController.terminateSite=SECURITY_SITE_MANAGE",
            "SiteRateController.add=SECURITY_BILLING_MANAGE",
            "SiteRateController.end=SECURITY_BILLING_MANAGE",
            "SiteRateController.list=SECURITY_BILLING_MANAGE",
            "WorkingTimePolicyController.add=SECURITY_ROSTER_MANAGE",
            "WorkingTimePolicyController.assign=SECURITY_ROSTER_MANAGE");

    private static final Pattern CLASS = Pattern.compile("\\n(?:public\\s+)?(?:final\\s+)?class\\s+(\\w+)");
    private static final Pattern MAPPING = Pattern.compile("@(Get|Post|Put|Delete|Patch)Mapping(?:\\(([^)]*)\\))?");
    private static final Pattern SIGNATURE = Pattern.compile("public\\s+[^\\n]*?\\s(\\w+)\\(");
    private static final Pattern PRE = Pattern.compile("@PreAuthorize\\(\"([^\"]*)\"\\)");

    /** Controller.method to the @PreAuthorize text that guards it (the method's own, else the class's). */
    private static Map<String, String> guards() throws IOException {
        Map<String, String> out = new TreeMap<>();
        try (Stream<Path> files = Files.list(API)) {
            for (Path f : files.filter(p -> p.getFileName().toString().endsWith("Controller.java")).sorted().toList()) {
                String source = Files.readString(f);
                Matcher c = CLASS.matcher(source);
                if (!c.find()) continue;
                Matcher classRule = PRE.matcher(source.substring(0, c.start() + 1));
                String classGuard = classRule.find() ? classRule.group(1) : null;
                String body = source.substring(c.end());
                Matcher m = MAPPING.matcher(body);
                while (m.find()) {
                    Matcher sig = SIGNATURE.matcher(body);
                    if (!sig.find(m.end())) continue;
                    int start = Math.max(0, body.lastIndexOf("\n    }\n", m.start()));
                    Matcher rule = PRE.matcher(body.substring(start, sig.start()));
                    String guard = rule.find() ? rule.group(1) : classGuard;
                    out.put(c.group(1) + "." + sig.group(1), guard);
                }
            }
        }
        return out;
    }

    @Test
    @DisplayName("each of the 104 moved routes asks for exactly its new permission")
    void movedRoutesAskForTheirNewPermission() throws IOException {
        Map<String, String> guards = guards();
        assertThat(MOVED).hasSize(104);
        List<String> wrong = new ArrayList<>();
        for (String row : MOVED) {
            String[] kv = row.split("=");
            String expected = "hasAuthority('" + kv[1] + "')";
            if (!expected.equals(guards.get(kv[0]))) wrong.add(kv[0] + " expected " + expected + " but is " + guards.get(kv[0]));
        }
        assertThat(wrong).isEmpty();
    }

    @Test
    @DisplayName("no other route asks for one of the ten new permissions")
    void newPermissionsGuardNothingElse() throws IOException {
        Set<String> moved = new TreeSet<>();
        for (String row : MOVED) moved.add(row.split("=")[0]);
        List<String> stray = new ArrayList<>();
        for (var e : guards().entrySet()) {
            if (moved.contains(e.getKey()) || e.getValue() == null) continue;
            for (String p : NEW_PERMISSIONS) if (e.getValue().contains("'" + p + "'")) stray.add(e.getKey() + " " + e.getValue());
        }
        assertThat(stray).isEmpty();
    }

    @Test
    @DisplayName("the ten permissions are each used by at least one route, and the counts are the ones that were approved")
    void countsPerPermission() {
        Map<String, Integer> counts = new TreeMap<>();
        for (String row : MOVED) counts.merge(row.split("=")[1], 1, Integer::sum);
        assertThat(counts).containsExactlyInAnyOrderEntriesOf(Map.ofEntries(
                Map.entry("SECURITY_ATTENDANCE_OVERRIDE", 8), Map.entry("SECURITY_ROSTER_MANAGE", 18),
                Map.entry("SECURITY_INCIDENT_MANAGE", 9), Map.entry("SECURITY_INCIDENT_CLOSE", 2),
                Map.entry("SECURITY_CONTROL_ROOM", 7), Map.entry("SECURITY_PATROL_MANAGE", 4),
                Map.entry("SECURITY_SITE_MANAGE", 30), Map.entry("SECURITY_BILLING_MANAGE", 10),
                Map.entry("SECURITY_CLIENT_PORTAL_MANAGE", 10), Map.entry("SECURITY_ARMOURY_ADMIN", 6)));
    }

    @Test
    @DisplayName("the migration registers all ten with metadata and grants them to the holders of the old permission")
    void migrationRegistersAndGrants() throws IOException {
        String sql = Files.readString(Path.of("src/main/resources/db/migration/V1361__security_permission_split_round1.sql"));
        for (String p : NEW_PERMISSIONS) {
            assertThat(sql).as(p + " registered").contains("(gen_random_uuid(), '" + p + "',");
            assertThat(sql).as(p + " granted").contains("('" + p + "',");
        }
        assertThat(sql).contains("module_key").contains("token_version = t.token_version + 1");
        // The billing routes asked for SECURITY_ADMIN, so its holders get SECURITY_BILLING_MANAGE; nobody else does.
        assertThat(sql).contains("('SECURITY_BILLING_MANAGE',       'SECURITY_ADMIN')");
        assertThat(sql).doesNotContain("('SECURITY_BILLING_MANAGE',       'SECURITY_MANAGE')");
    }

    @Test
    @DisplayName("every template permission that is new is one of the ten, and the narrow templates carry no coarse permission")
    void templates() {
        var all = SecurityRoleTemplates.all();
        for (String key : List.of("SITE_SUPERVISOR", "OPERATIONS_MANAGER", "CONTROL_ROOM_DISPATCHER", "ROSTERING_OFFICER",
                "BILLING_OFFICER", "CLIENT_SERVICES", "ARMOURY_ADMINISTRATOR")) {
            var t = all.get(key);
            assertThat(t).as(key).isNotNull();
            assertThat(t.permissions()).as(key).doesNotContain("SECURITY_MANAGE", "SECURITY_ADMIN");
            assertThat(t.permissions()).as(key).contains("SECURITY_READ");
        }
        // The three templates that used to mean "everything SECURITY_MANAGE allowed" still mean it.
        for (String key : List.of("CONTROL_ROOM_OPERATOR", "FIELD_SUPERVISOR", "SECURITY_ADMIN"))
            assertThat(all.get(key).permissions()).as(key).containsAll(List.of(
                    "SECURITY_ATTENDANCE_OVERRIDE", "SECURITY_ROSTER_MANAGE", "SECURITY_INCIDENT_MANAGE", "SECURITY_INCIDENT_CLOSE",
                    "SECURITY_CONTROL_ROOM", "SECURITY_PATROL_MANAGE", "SECURITY_SITE_MANAGE", "SECURITY_CLIENT_PORTAL_MANAGE"));
        // Whoever administers the armoury does not issue from it.
        assertThat(all.get("SECURITY_ADMIN").permissions()).contains("SECURITY_ARMOURY_ADMIN").doesNotContain("SECURITY_ARMOURY_ISSUE");
    }

    @Test
    @DisplayName("the four new pairs are flagged and the existing ones still are")
    void conflicts() {
        assertThat(SecurityRoleTemplates.conflictsIn(Set.of("SECURITY_ATTENDANCE_OVERRIDE", "SECURITY_PAYROLL_APPROVE"))).hasSize(1);
        assertThat(SecurityRoleTemplates.conflictsIn(Set.of("SECURITY_ATTENDANCE_OVERRIDE", "SECURITY_PAYROLL_MANAGE"))).hasSize(1);
        assertThat(SecurityRoleTemplates.conflictsIn(Set.of("SECURITY_ARMOURY_ISSUE", "SECURITY_ARMOURY_ADMIN"))).hasSize(1);
        assertThat(SecurityRoleTemplates.conflictsIn(Set.of("SECURITY_GUARD_BANKING_MANAGE", "SECURITY_PAYROLL_PAY"))).hasSize(1);
        assertThat(SecurityRoleTemplates.conflictsIn(Set.of("SECURITY_PAYROLL_APPROVE", "SECURITY_PAYROLL_PAY"))).hasSize(1);
        assertThat(SecurityRoleTemplates.conflictsIn(Set.of("SECURITY_ROSTER_MANAGE", "SECURITY_ATTENDANCE_OVERRIDE"))).isEmpty();
    }
}
