package za.co.handyflow.platform.apikeys.domain.rules;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Platform API key rules (0960, owner decision 0800), and how the service, controller and migration are wired. */
class PlatformApiKeyRulesTest {
    private static final Instant NOW = Instant.parse("2026-12-23T10:00:00Z");
    private static final String SECRET = "A".repeat(43);

    @Test void aKeyIsFormattedAndParsedBackAndNothingElseParses() {
        String k = PlatformApiKeyRules.format(true, "ab12cd34", SECRET);
        assertThat(k).isEqualTo("hfk_l_ab12cd34_" + SECRET);
        PlatformApiKeyRules.Parsed p = PlatformApiKeyRules.parse("  " + k + " ");
        assertThat(p != null && p.live() && p.id().equals("ab12cd34") && p.secret().equals(SECRET)).isTrue();
        assertThat(PlatformApiKeyRules.parse(PlatformApiKeyRules.format(false, "ab12cd34", SECRET)).live()).isFalse();
        for (String bad : new String[]{null, "", "hfk_x_ab12cd34_" + SECRET, "hfk_l_AB12CD34_" + SECRET, "hfk_l_ab12cd3_" + SECRET, "hfk_l_ab12cd34_" + "A".repeat(42),
                "hfk_l_ab12cd34_" + "A".repeat(44), "Bearer " + k, k + "x"}) assertThat(PlatformApiKeyRules.parse(bad) == null).as(String.valueOf(bad)).isTrue();
    }

    @Test void theHashIsSha256HexAndComparedInConstantTime() {
        assertThat(PlatformApiKeyRules.hash("abc")).isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
        assertThat(PlatformApiKeyRules.sameHash("aa", "aa")).isTrue();
        assertThat(PlatformApiKeyRules.sameHash("aa", "ab")).isFalse();
        assertThat(PlatformApiKeyRules.sameHash(null, "ab")).isFalse();
    }

    @Test void permissionsMustBeExplicitAndNeverIncludeKeyManagement() {
        assertThat(PlatformApiKeyRules.permissionsProblem(List.of("INVOICE_READ", "CUSTOMER_READ")) == null).isTrue();
        assertThat(PlatformApiKeyRules.permissionsProblem(null) != null).isTrue();
        assertThat(PlatformApiKeyRules.permissionsProblem(List.of()) != null).isTrue();
        assertThat(PlatformApiKeyRules.permissionsProblem(List.of("*")) != null).isTrue();
        assertThat(PlatformApiKeyRules.permissionsProblem(List.of("INVOICE_*")) != null).isTrue();
        assertThat(PlatformApiKeyRules.permissionsProblem(List.of("invoice_read")) != null).isTrue();
        assertThat(PlatformApiKeyRules.permissionsProblem(List.of("INVOICE_READ", "INVOICE_READ")) != null).isTrue();
        assertThat(PlatformApiKeyRules.permissionsProblem(List.of("PLATFORM_API_KEYS_MANAGE")) != null).isTrue();
        assertThat(PlatformApiKeyRules.permissionsProblem(List.of("PLATFORM_API_KEYS_APPROVE")) != null).isTrue();
        List<String> fifty = java.util.stream.IntStream.range(0, 50).mapToObj(i -> "PERM_NUMBER_" + i).toList();
        assertThat(PlatformApiKeyRules.permissionsProblem(fifty) == null).isTrue();
        assertThat(PlatformApiKeyRules.permissionsProblem(java.util.stream.IntStream.range(0, 51).mapToObj(i -> "PERM_NUMBER_" + i).toList()) != null).isTrue();
    }

    @Test void sensitiveFinancialAndAdministratorRightsMakeAKeyHighRisk() {
        assertThat(PlatformApiKeyRules.isHighRisk("INVOICE_READ", "NORMAL")).isFalse();
        assertThat(PlatformApiKeyRules.isHighRisk("INVOICE_READ", "FINANCIAL")).isTrue();
        assertThat(PlatformApiKeyRules.isHighRisk("INVOICE_READ", "SENSITIVE")).isTrue();
        assertThat(PlatformApiKeyRules.isHighRisk("WAREHOUSING_ADMIN", "NORMAL")).isTrue();
        assertThat(PlatformApiKeyRules.isHighRisk("PAYROLL_RUN", "NORMAL")).isTrue();
        assertThat(PlatformApiKeyRules.isHighRisk("USER_UPDATE", "NORMAL")).isTrue();
        assertThat(PlatformApiKeyRules.isHighRisk("SETTINGS_MANAGE", null)).isTrue();
        assertThat(PlatformApiKeyRules.isHighRisk("CUSTOMER_READ", null)).isFalse();
    }

    @Test void aHighRiskKeyMustExpireAndWaitsForASecondPerson() {
        assertThat(PlatformApiKeyRules.expiryProblem(null, false, NOW) == null).isTrue();
        assertThat(PlatformApiKeyRules.expiryProblem(null, true, NOW) != null).isTrue();
        assertThat(PlatformApiKeyRules.expiryProblem(NOW.plusSeconds(1), true, NOW) == null).isTrue();
        assertThat(PlatformApiKeyRules.expiryProblem(NOW, false, NOW) != null).isTrue();
        assertThat(PlatformApiKeyRules.expiryProblem(NOW.minusSeconds(5), false, NOW) != null).isTrue();
        assertThat(PlatformApiKeyRules.initialStatus(true)).isEqualTo("PENDING_APPROVAL");
        assertThat(PlatformApiKeyRules.initialStatus(false)).isEqualTo("ACTIVE");
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        assertThat(PlatformApiKeyRules.approvalProblem(a, a) != null).isTrue();
        assertThat(PlatformApiKeyRules.approvalProblem(a, b) == null).isTrue();
        assertThat(PlatformApiKeyRules.approvalProblem(a, null) != null).isTrue();
    }

    @Test void onlyAnActiveUnexpiredKeyIsUsable() {
        assertThat(PlatformApiKeyRules.usable("ACTIVE", null, NOW)).isTrue();
        assertThat(PlatformApiKeyRules.usable("ACTIVE", NOW.plusSeconds(1), NOW)).isTrue();
        assertThat(PlatformApiKeyRules.usable("ACTIVE", NOW, NOW)).isFalse();
        assertThat(PlatformApiKeyRules.effectiveStatus("ACTIVE", NOW.minusSeconds(1), NOW)).isEqualTo("EXPIRED");
        assertThat(PlatformApiKeyRules.usable("PENDING_APPROVAL", null, NOW)).isFalse();
        assertThat(PlatformApiKeyRules.usable("REVOKED", null, NOW)).isFalse();
    }

    @Test void nobodyCanGiveAKeyMoreThanTheyHold() {
        assertThat(PlatformApiKeyRules.notHeldProblem(List.of("A_B_C"), Set.of("A_B_C", "X_Y_Z")) == null).isTrue();
        assertThat(PlatformApiKeyRules.notHeldProblem(List.of("A_B_C", "D_E_F"), Set.of("A_B_C")) != null).isTrue();
        assertThat(PlatformApiKeyRules.notHeldProblem(List.of("A_B_C"), null) != null).isTrue();
    }

    @Test void namesIntegrationsEnvironmentsAndReasonsAreChecked() {
        assertThat(PlatformApiKeyRules.nameProblem("ab") != null && PlatformApiKeyRules.nameProblem(null) != null && PlatformApiKeyRules.nameProblem("Accounting sync") == null).isTrue();
        assertThat(PlatformApiKeyRules.integrationProblem("accounting-sync") == null).isTrue();
        assertThat(PlatformApiKeyRules.integrationProblem("Accounting") != null && PlatformApiKeyRules.integrationProblem("a") != null && PlatformApiKeyRules.integrationProblem(null) != null).isTrue();
        assertThat(PlatformApiKeyRules.environment(" live ")).isEqualTo("LIVE");
        boolean threw = false;
        try { PlatformApiKeyRules.environment("prod"); } catch (IllegalArgumentException e) { threw = true; }
        assertThat(threw).isTrue();
        assertThat(PlatformApiKeyRules.reasonProblem("four") != null && PlatformApiKeyRules.reasonProblem("fives") == null).isTrue();
    }

    // ── wiring ──
    private static final String BASE = "src/main/java/za/co/handyflow/platform/apikeys/";
    private static String code(String f) throws IOException {
        return Files.readString(Path.of(BASE + f)).replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)//.*$", "");
    }

    @Test void theSecretIsNeverStoredLoggedOrLeftInToString() throws IOException {
        String s = code("application/internal/PlatformApiKeyService.java");
        assertThat(s.contains("PlatformApiKeyRules.hash(full)")).isTrue();
        assertThat(s.contains("secret=<hidden>")).isTrue();
        for (String line : s.split("\n")) if (line.contains("log.")) assertThat(line.contains("secret") || line.contains("full")).as(line).isFalse();
        assertThat(s.contains("SecureRandom")).isTrue();
        assertThat(s.contains("new Random(") || s.contains("Math.random")).isFalse();
        assertThat(s.contains("DELETE")).isFalse();
        String c = code("api/PlatformApiKeyController.java");
        assertThat(c.split(java.util.regex.Pattern.quote("\"Cache-Control\", \"no-store\"")).length - 1).isEqualTo(1);
        assertThat(c.contains("noStore(")).isTrue();
    }

    @Test void theServiceChecksBeforeItWritesAndEveryQueryIsForOneCompany() throws IOException {
        String s = code("application/internal/PlatformApiKeyService.java");
        int insert = s.indexOf("INSERT INTO platform_api_keys");
        assertThat(insert > 0).isTrue();
        for (String guard : new String[]{"permissionsProblem(", "notHeldProblem(", "expiryProblem(", "nameProblem(", "integrationProblem(", "environment("})
            assertThat(s.indexOf(guard) > 0 && s.indexOf(guard) < insert).as(guard).isTrue();
        assertThat(s.contains("approvalProblem(k.createdBy(), approver)")).isTrue();
        assertThat(s.contains("AND status = 'PENDING_APPROVAL'")).isTrue();
        for (String q : new String[]{"WHERE tenant_id = ? ORDER BY created_at DESC", "WHERE tenant_id = ? AND id = ?", "tenant_id = ? AND key_id = ?",
                "WHERE tenant_id = ? AND id = ? AND status = 'PENDING_APPROVAL'", "WHERE tenant_id = ? AND id = ? AND status <> 'REVOKED'"})
            assertThat(s.contains(q.replace("WHERE tenant_id = ? AND id = ? AND status = 'PENDING_APPROVAL'", "WHERE tenant_id = ? AND id = ? AND status = 'PENDING_APPROVAL'"))).as(q).isTrue();
        assertThat(s.contains("old.permissions()") && s.contains("old.expiresAt()")).isTrue();
        assertThat(s.contains("\"API_KEY_\" + event")).isTrue();
    }

    @Test void theEndpointsNeedTheKeyRightsAndApprovalIsItsOwnRight() throws IOException {
        String c = code("api/PlatformApiKeyController.java");
        assertThat(c.contains("MANAGE = \"hasAuthority('PLATFORM_API_KEYS_MANAGE')\"")).isTrue();
        assertThat(c.contains("APPROVE = \"hasAuthority('PLATFORM_API_KEYS_APPROVE')\"")).isTrue();
        int approve = c.indexOf("@PostMapping(\"/{id}/approve\")");
        assertThat(c.substring(approve, approve + 80).contains("@PreAuthorize(APPROVE)")).isTrue();
        assertThat(c.split(java.util.regex.Pattern.quote("@PreAuthorize(MANAGE)")).length - 1).isEqualTo(7);
        assertThat(c.contains("isAuthenticated()") || c.contains("permitAll")).isFalse();
    }

    @Test void theMigrationKeepsCredentialsFixedAndHistoryAppendOnly() throws IOException {
        String m = Files.readString(Path.of("src/main/resources/db/migration/V1486__platform_api_keys.sql"));
        for (String must : new String[]{"CHECK (NOT high_risk OR expires_at IS NOT NULL)", "approved_by <> created_by", "NOT ('*' = ANY(permissions))",
                "BEFORE UPDATE OR DELETE ON platform_api_keys", "BEFORE UPDATE OR DELETE ON platform_api_key_events", "A revoked API key cannot be brought back",
                "secret_hash   CHAR(64)", "'PLATFORM_API_KEYS_MANAGE'", "'PLATFORM_API_KEYS_APPROVE'", "r.name = 'ADMIN'"})
            assertThat(m.contains(must)).as(must).isTrue();
        assertThat(m.matches("(?is).*\\b(secret|raw_key|plain_key|api_key)\\s+(VARCHAR|TEXT|CHAR).*")).as("no column holds a secret").isFalse();
    }
}
