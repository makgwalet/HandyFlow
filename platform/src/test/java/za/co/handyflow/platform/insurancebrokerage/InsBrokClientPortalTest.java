package za.co.handyflow.platform.insurancebrokerage;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.insurancebrokerage.domain.rules.InsBrokClientLinkRules;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

class InsBrokClientPortalTest {

    private static String src(String rel) throws IOException {
        return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/insurancebrokerage/" + rel));
    }

    @Test void aLinkLastsSevenThirtyOrNinetyDays() {
        assertThat(InsBrokClientLinkRules.problem(null, 7)).isNull();
        assertThat(InsBrokClientLinkRules.problem("Mr Dlamini", 30)).isNull();
        assertThat(InsBrokClientLinkRules.problem("", 90)).isNull();
        assertThat(InsBrokClientLinkRules.problem(null, 10) != null).isTrue();
        assertThat(InsBrokClientLinkRules.problem(null, null) != null).isTrue();
    }

    @Test void theChoicesAreExactlySevenThirtyAndNinety() {
        assertThat(InsBrokClientLinkRules.DAYS.equals(java.util.List.of(7, 30, 90))).isTrue();
        assertThat(InsBrokClientLinkRules.problem(null, 365) != null).isTrue();
    }

    @Test void theNameIsShortAndHoldsNoIdentityNumber() {
        assertThat(InsBrokClientLinkRules.problem("x".repeat(101), 7) != null).isTrue();
        assertThat(InsBrokClientLinkRules.problem("x".repeat(100), 7)).isNull();
        assertThat(InsBrokClientLinkRules.problem("8001015009087", 7) != null).isTrue();
    }

    @Test void onlyA64CharacterHexSecretIsTried() {
        assertThat(InsBrokClientLinkRules.tokenFormatOk("a".repeat(64))).isTrue();
        assertThat(InsBrokClientLinkRules.tokenFormatOk("A".repeat(64))).isFalse();
        assertThat(InsBrokClientLinkRules.tokenFormatOk("a".repeat(63))).isFalse();
        assertThat(InsBrokClientLinkRules.tokenFormatOk("a".repeat(63) + "'")).isFalse();
        assertThat(InsBrokClientLinkRules.tokenFormatOk(null)).isFalse();
    }

    @Test void theHashIsSha256AndNotTheSecret() {
        String t = "a".repeat(64);
        String h = InsBrokClientLinkRules.hash(t);
        assertThat(h.length()).isEqualTo(64);
        assertThat(h.equals(t)).isFalse();
        assertThat(h.equals(InsBrokClientLinkRules.hash(t))).isTrue();
        assertThat(h.equals(InsBrokClientLinkRules.hash("b".repeat(64)))).isFalse();
    }

    @Test void expiredAndSwitchedOffLinksAreNotActive() {
        Instant now = Instant.parse("2026-12-23T10:00:00Z");
        assertThat(InsBrokClientLinkRules.state(now.plusSeconds(60), null, now)).isEqualTo("ACTIVE");
        assertThat(InsBrokClientLinkRules.state(now, null, now)).isEqualTo("EXPIRED");
        assertThat(InsBrokClientLinkRules.state(now.plusSeconds(60), now, now)).isEqualTo("REVOKED");
        assertThat(InsBrokClientLinkRules.state(null, null, now)).isEqualTo("EXPIRED");
    }

    @Test void quotesAndDraftsAreNotShown() {
        assertThat(InsBrokClientLinkRules.policyVisible("QUOTE")).isFalse();
        assertThat(InsBrokClientLinkRules.policyVisible("ACTIVE")).isTrue();
        assertThat(InsBrokClientLinkRules.policyVisible("CANCELLED")).isTrue();
        assertThat(InsBrokClientLinkRules.invoiceVisible("DRAFT")).isFalse();
        assertThat(InsBrokClientLinkRules.invoiceVisible("SENT")).isTrue();
        assertThat(InsBrokClientLinkRules.invoiceVisible(null)).isFalse();
    }

    // ── wiring ──

    @Test void theSecretIsStoredHashedAndShownOnlyInTheIssuedAnswer() throws Exception {
        String s = src("application/internal/InsBrokClientLinkService.java");
        assertThat(s.contains("InsBrokClientLinkRules.hash(token.toString())")).isTrue();
        assertThat(s.contains("new SecureRandom()")).isTrue();
        // the token is only ever put into the path of the issued answer, never into history, logs or errors
        Matcher m = Pattern.compile("token").matcher(s);
        int uses = 0; while (m.find()) uses++;
        assertThat(s.contains("log.")).isFalse();
        assertThat(s.contains("\"/brokerage-client/\" + token")).isTrue();
        String hist = s.substring(s.indexOf("history.record"), s.indexOf("return new Issued"));
        assertThat(hist.contains("token")).isFalse();
        assertThat(uses > 0).isTrue();
    }

    @Test void makingAndSwitchingOffALinkChecksTheClientIsOneThePersonMaySee() throws Exception {
        String s = src("application/internal/InsBrokClientLinkService.java");
        assertThat(s.split("access\\.requireClient\\(", -1).length - 1 >= 3).isTrue();
        String revoke = s.substring(s.indexOf("public LinkRow revoke"), s.indexOf("private LinkRow one"));
        assertThat(revoke.contains("access.requireClient(tenantId, row.clientId())")).isTrue();
        assertThat(revoke.contains("one(tenantId, linkId)")).isTrue();
    }

    @Test void theStaffEndpointsNeedManageOrAdmin() throws Exception {
        String s = src("api/InsBrokClientLinkController.java");
        assertThat(s.split("@PreAuthorize\\(\"hasAnyAuthority\\('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN'\\)\"\\)", -1).length - 1).isEqualTo(3);
        assertThat(s.contains("READ")).isFalse();
    }

    @Test void theClientPageIsReadOnlyOneClientAndNeverCached() throws Exception {
        String c = src("api/InsBrokClientPortalController.java");
        assertThat(c.contains("@GetMapping")).isTrue();
        for (String bad : new String[]{"@PostMapping", "@PutMapping", "@DeleteMapping", "@PatchMapping", "@RequestBody", "MultipartFile"}) assertThat(c.contains(bad)).isFalse();
        assertThat(c.contains("CacheControl.noStore()")).isTrue();
        assertThat(c.contains("portal.resolve(token, req.getRemoteAddr())")).isTrue();
        String s = src("application/internal/InsBrokClientPortalService.java");
        assertThat(s.contains("jdbc.update(\"INSERT")).isFalse();
        assertThat(s.contains("jdbc.update(\"DELETE")).isFalse();
        assertThat(s.contains("rateLimiter.tryConsume(\"brokerage:client:\"")).isTrue();
        // every data query is for the link's own company and the link's own client
        assertThat(s.contains("WHERE p.tenant_id = ? AND p.client_id = ?")).isTrue();
        assertThat(s.contains("WHERE v.tenant_id = ? AND v.client_id = ?")).isTrue();
        assertThat(s.contains("l.token_hash = ?")).isTrue();
        assertThat(s.contains("c.active = true")).isTrue();
    }

    @Test void theClientSeesNoStaffOnlyOrPersonalFields() throws Exception {
        String s = src("application/internal/InsBrokClientPortalService.java");
        String code = s.replaceAll("(?s)/\\*.*?\\*/", "");
        for (String bad : new String[]{"commission_rate", "adviser", "notes", "cancel_reason", "contact_", "registration_or_id_number", "bank", "ledger", "journal", "split"})
            assertThat(code.contains(bad)).isFalse();
        assertThat(code.contains("log.")).isFalse();
    }

    @Test void theInvoiceBalanceNeverGoesBelowZero() throws Exception {
        String s = src("application/internal/InsBrokClientPortalService.java");
        assertThat(s.contains("total.subtract(paid).subtract(credited).max(BigDecimal.ZERO)")).isTrue();
    }

    @Test void feesAreShownOnlyOnALinkThatAskedForThemAndNeverWithTheNoteOrWaiveReason() throws Exception {
        String s = src("application/internal/InsBrokClientPortalService.java");
        assertThat(s.contains("if (l.showFees()) {")).isTrue();
        int i = s.indexOf("FROM insbrok_client_fees");
        String q = s.substring(s.lastIndexOf("SELECT", i), s.indexOf("LIMIT 200", i));
        assertThat(q.contains("WHERE tenant_id = ? AND client_id = ?")).isTrue();
        for (String bad : new String[]{"note", "waive_reason", "created_by", "policy_id"}) assertThat(q.contains(bad)).isFalse();
        assertThat(s.contains("InsBrokRules.looksLikeIdNumber(ref) ? null : ref")).isTrue();
        String l = src("application/internal/InsBrokClientLinkService.java");
        assertThat(l.contains("Boolean.TRUE.equals(req.showFees())") || src("api/InsBrokClientLinkController.java").contains("Boolean.TRUE.equals(req.showFees())")).isTrue();
        assertThat(l.contains("SELECT id, client_id, label, show_fees, expires_at")).isTrue();
        assertThat(l.contains("created_name, show_fees) VALUES (?,?,?,?,?,?,?,?,?)")).isTrue();
        String m = Files.readString(Path.of("src/main/resources/db/migration/V1476__insbrok_client_links_show_fees.sql"));
        assertThat(m.contains("show_fees BOOLEAN NOT NULL DEFAULT FALSE")).isTrue();
    }
}
