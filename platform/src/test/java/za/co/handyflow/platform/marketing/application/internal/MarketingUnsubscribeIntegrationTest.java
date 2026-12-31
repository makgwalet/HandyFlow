package za.co.handyflow.platform.marketing.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import za.co.handyflow.platform.identity.SignUpDatabase;
import za.co.handyflow.platform.marketing.dto.CreateCampaignRequest;
import za.co.handyflow.platform.marketing.dto.FormDtos.SubmitRequest;
import za.co.handyflow.platform.marketing.dto.ImportContactsRequest;
import za.co.handyflow.platform.marketing.dto.ImportContactsResult;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Whoever unsubscribed gets no email again, by any way in, until they ask for it themselves. Needs Docker; skipped, not failed, without it. */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class MarketingUnsubscribeIntegrationTest {

    @Container static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource static void database(DynamicPropertyRegistry r) { SignUpDatabase.use(PG, r); }

    private static final String THABO = "thabo@example.com", OTHER = "other@example.com";
    private static final String DECLARED = "I confirm that each contact has given consent.";

    @Autowired JdbcTemplate jdbc;
    @Autowired MarketingService marketing;
    @Autowired MarketingPublicService forms;
    @Autowired MarketingJourneyEngine journeys;
    @MockitoBean EmailService email;

    private TenantId t;
    private UUID staff;

    /** Thabo opted in and unsubscribed. Someone else stays, so that every send has a recipient. */
    @BeforeEach void company() {
        jdbc.update("UPDATE mkt_journeys SET status = 'PAUSED'");
        t = newCompany();
        staff = UUID.randomUUID();
        optIn(t, OTHER);
        optIn(t, THABO);
        unsubscribe(t);
    }

    // ── every way in ──────────────────────────────────────────────────────────

    @Test @DisplayName("Import with consent: left out, and the next campaign has no email for them")
    void importing() {
        ImportContactsResult r = upload("list.csv", THABO, "new@example.com", "not an address");
        assertEquals(List.of(OTHER, "new@example.com"), launch(t));
        assertEquals(3, r.rows());
        assertEquals(1, r.imported());
        assertEquals(List.of(new ImportContactsResult.LeftOut(THABO, "UNSUBSCRIBED"), new ImportContactsResult.LeftOut("not an address", "INVALID")), r.leftOut());
    }

    @Test @DisplayName("Opt-in by staff: refused, and it says how the person can come back")
    void staffOptIn() {
        HandyFlowException e = assertThrows(HandyFlowException.class, () -> marketing.optIn(t, staff, " Thabo@Example.com ", "Thabo", "PHONE", "He said so"));
        assertEquals("CONTACT_SUPPRESSED", e.getErrorCode());
        assertTrue(e.getMessage().contains("public sign-up form"));
        assertEquals(List.of(OTHER), launch(t));
    }

    @Test @DisplayName("Sync from Customers: no email, also when the contact is new to Marketing")
    void syncFromCustomers() {
        jdbc.update("DELETE FROM mkt_contact_preferences WHERE tenant_id = ? AND email = ?", t.getValue(), THABO);
        UUID customer = customer();
        marketing.syncCrmContacts(t);
        upload("after-sync.csv", THABO);
        assertEquals(customer, jdbc.queryForObject("SELECT entity_id FROM mkt_contact_preferences WHERE tenant_id = ? AND email = ?", UUID.class, t.getValue(), THABO));
        assertEquals(List.of(OTHER), launch(t));
        assertEquals(0, count("SELECT count(*) FROM customer_consent WHERE customer_id = ?", customer), "and Customers has no consent for it");
    }

    @Test @DisplayName("Journey: the person is not enrolled")
    void journey() {
        UUID j = UUID.randomUUID();
        jdbc.update("INSERT INTO mkt_journeys (id, tenant_id, name, trigger_type, status, steps, activated_at) VALUES (?, ?, 'Welcome', 'OPTED_IN', 'ACTIVE', "
                + "CAST('[{\"type\":\"WAIT\",\"amount\":1,\"unit\":\"DAYS\"}]' AS jsonb), now() - interval '1 day')", j, t.getValue());
        upload("journey.csv", THABO);
        journeys.enrollTickNow();
        assertEquals(List.of(OTHER), jdbc.queryForList("SELECT email FROM mkt_journey_enrollments WHERE journey_id = ?", String.class, j));
    }

    @Test @DisplayName("Scheduled campaign, made before the unsubscribe and launched after an import")
    void scheduledCampaign() {
        UUID c = campaign(t, Instant.now().plusSeconds(3600));
        upload("scheduled.csv", THABO);
        marketing.launchDueCampaign(new MarketingService.DueCampaign(t, c));
        assertEquals(List.of(OTHER), queued(c));
    }

    @Test @DisplayName("Email that was already waiting is stopped by the unsubscribe")
    void waitingEmail() {
        TenantId mine = newCompany();
        optIn(mine, THABO);
        UUID c = campaign(mine, null);
        marketing.launchCampaign(mine, c);
        assertEquals(List.of(THABO), queued(c));
        unsubscribe(mine);
        assertEquals(List.of(), queued(c));
    }

    @Test @DisplayName("Another company where the same person is a contact is not affected")
    void otherCompany() {
        TenantId other = newCompany();
        optIn(other, THABO);
        assertEquals(List.of(THABO), launch(other));
        assertEquals(0, count("SELECT count(*) FROM mkt_suppression_entries WHERE tenant_id = ?", other.getValue()));
    }

    // ── the way back ──────────────────────────────────────────────────────────

    @Test @DisplayName("A public form that is confirmed by email: new consent, and the entry is lifted because the person asked")
    void comesBack() {
        UUID customer = customer();
        jdbc.update("UPDATE mkt_contact_preferences SET entity_type = 'CUSTOMER', entity_id = ? WHERE tenant_id = ? AND email = ?", customer, t.getValue(), THABO);
        String link = signUp(THABO);
        assertEquals(List.of(OTHER), launch(t), "asking alone changes nothing");
        forms.confirm(link);
        assertEquals("asked by the person", jdbc.queryForObject("SELECT lift_reason FROM mkt_suppression_entries WHERE tenant_id = ? AND lifted_by IS NULL AND lifted_at IS NOT NULL", String.class, t.getValue()));
        assertEquals(1, count("SELECT count(*) FROM mkt_consent_evidence WHERE tenant_id = ? AND email = '" + THABO + "' AND event_type = 'OPT_IN' AND source = 'WEB_FORM' AND evidence_text LIKE '%confirmed by email%'", t.getValue()));
        assertEquals(1, count("SELECT count(*) FROM customer_consent WHERE customer_id = ? AND withdrawn_at IS NULL", customer));
        assertEquals(List.of(OTHER, THABO), launch(t));

        unsubscribe(t);
        upload("again.csv", THABO);
        assertEquals(List.of(OTHER), launch(t), "and they can leave again");
    }

    @Test @DisplayName("Someone whom an import had switched on again earlier can also come back, with a consent of their own")
    void comesBackAfterAnOldImport() {
        jdbc.update("UPDATE mkt_contact_preferences SET email_opted_in = TRUE WHERE tenant_id = ? AND email = ?", t.getValue(), THABO);
        assertEquals(List.of(OTHER), launch(t));
        forms.confirm(signUp(THABO));
        assertEquals(1, count("SELECT count(*) FROM mkt_consent_evidence WHERE tenant_id = ? AND email = '" + THABO + "' AND event_type = 'OPT_IN' AND source = 'WEB_FORM'", t.getValue()));
        assertEquals(List.of(OTHER, THABO), launch(t));
    }

    @Test @DisplayName("A confirmation link from before the unsubscribe does not count")
    void oldLink() {
        String link = signUp(THABO);
        jdbc.update("UPDATE mkt_optin_requests SET created_at = now() - interval '1 hour' WHERE tenant_id = ?", t.getValue());
        assertEquals("CONFIRM_EXPIRED", assertThrows(HandyFlowException.class, () -> forms.confirm(link)).getErrorCode());
        assertEquals(List.of(OTHER), launch(t));
    }

    @Test @DisplayName("A bounce, a complaint and an entry by staff stay closed to the form, also after an unsubscribe")
    void bouncesAndComplaints() {
        for (String reason : List.of("HARD_BOUNCE", "COMPLAINT", "MANUAL")) {
            String address = reason.toLowerCase() + "@example.com";
            marketing.applyDeliverySuppression(t, address, reason, "TEST", null);
            form(address);
        }
        String link = signUp(THABO);
        marketing.applyDeliverySuppression(t, THABO, "COMPLAINT", "TEST", "spam report");
        assertEquals("CONTACT_SUPPRESSED", assertThrows(HandyFlowException.class, () -> forms.confirm(link)).getErrorCode());
        assertEquals(1, count("SELECT count(*) FROM mkt_optin_requests WHERE tenant_id = ?", t.getValue()), "only Thabo's, from before the complaint");
        assertEquals("COMPLAINT", jdbc.queryForObject("SELECT reason FROM mkt_suppression_entries WHERE tenant_id = ? AND email = ? AND lifted_at IS NULL", String.class, t.getValue(), THABO));
        marketing.applyDeliverySuppression(t, THABO, "UNSUBSCRIBED", "TEST", null);
        assertEquals("COMPLAINT", jdbc.queryForObject("SELECT reason FROM mkt_suppression_entries WHERE tenant_id = ? AND email = ? AND lifted_at IS NULL", String.class, t.getValue(), THABO), "never the weaker one");
    }

    // ── the record of a file ──────────────────────────────────────────────────

    @Test @DisplayName("Who uploaded, the file, its rows, what was left out and the declaration are kept; the contact's own record names the file")
    void recordOfTheFile() {
        ImportContactsResult r = upload("June list.csv", THABO, "new@example.com");
        assertEquals(1, count("SELECT count(*) FROM mkt_contact_imports WHERE id = '" + r.importId() + "' AND tenant_id = ? AND uploaded_by = '" + staff
                + "' AND file_name = 'June list.csv' AND row_count = 2 AND imported_count = 1 AND left_out_count = 1 AND left_out_reasons = 'UNSUBSCRIBED 1' AND declaration = '" + DECLARED + "'", t.getValue()));
        assertEquals(1, count("SELECT count(*) FROM mkt_consent_evidence WHERE tenant_id = ? AND email = 'new@example.com' AND event_type = 'IMPORT_DECLARATION' AND evidence_text LIKE '%\"June list.csv\"%'", t.getValue()));
    }

    @Test @DisplayName("Without the declaration nobody is opted in; a file that asks for no opt-in needs none")
    void declaration() {
        var row = new ImportContactsRequest.ContactEntry("new@example.com", null, true);
        assertEquals("DECLARATION_REQUIRED", assertThrows(HandyFlowException.class, () -> marketing.importContacts(t, staff, new ImportContactsRequest(List.of(row), "IMPORT", "a.csv", " "))).getErrorCode());
        var plain = new ImportContactsRequest.ContactEntry("new@example.com", null, false);
        assertEquals(1, marketing.importContacts(t, staff, new ImportContactsRequest(List.of(plain), "IMPORT", null, null)).imported());
        assertEquals(List.of(OTHER), launch(t));
    }

    @Test @DisplayName("A scheduled campaign with nobody left is marked as failed, with the reason, and is not tried again")
    void nobodyLeft() {
        TenantId mine = newCompany();
        optIn(mine, THABO);
        UUID c = campaign(mine, Instant.now().plusSeconds(3600));
        unsubscribe(mine);
        marketing.launchDueCampaign(new MarketingService.DueCampaign(mine, c));
        assertEquals(1, count("SELECT count(*) FROM mkt_campaigns WHERE tenant_id = ? AND status = 'FAILED' AND pause_reason LIKE 'No eligible recipients%'", mine.getValue()));
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    private TenantId newCompany() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO tenants (id, tenant_id, name, slug, email, status) VALUES (?, ?, 'Bakery', ?, ?, 'ACTIVE')", id, id, "m-" + id, id + "@example.com");
        jdbc.update("INSERT INTO mkt_forms (id, tenant_id, slug, name, title, consent_text) VALUES (?, ?, ?, 'News', 'News', 'Yes, email me the news.')", UUID.randomUUID(), id, slug(id));
        return TenantId.of(id);
    }

    private static String slug(UUID company) { return company.toString().substring(0, 18); }

    private UUID customer() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO customers (id, tenant_id, name, email, customer_type, created_at) VALUES (?, ?, 'Thabo', ?, 'CUSTOMER', now())", id, t.getValue(), THABO);
        return id;
    }

    private void optIn(TenantId company, String address) { marketing.optIn(company, UUID.randomUUID(), address, null, "PHONE", "Asked for the newsletter"); }

    private void unsubscribe(TenantId company) {
        marketing.handleUnsubscribe(jdbc.queryForObject("SELECT unsubscribe_token FROM mkt_contact_preferences WHERE tenant_id = ? AND email = ?", String.class, company.getValue(), THABO));
    }

    private ImportContactsResult upload(String file, String... addresses) {
        return marketing.importContacts(t, staff, new ImportContactsRequest(java.util.Arrays.stream(addresses)
                .map(a -> new ImportContactsRequest.ContactEntry(a, null, true)).toList(), "IMPORT", file, DECLARED));
    }

    private void form(String address) { forms.submit(slug(t.getValue()), new SubmitRequest(address, null, null, true, null), "10.0.0." + (int) (Math.random() * 250)); }

    /** Fills in the public form. The link is only in the email, so the test puts one of its own in the place of its hash. */
    private String signUp(String address) {
        form(address);
        String link = UUID.randomUUID().toString();
        assertEquals(1, jdbc.update("UPDATE mkt_optin_requests SET token_hash = encode(sha256(convert_to(?, 'UTF8')), 'hex') WHERE tenant_id = ? AND email = ? AND confirmed_at IS NULL", link, t.getValue(), address));
        return link;
    }

    private UUID campaign(TenantId company, Instant at) {
        return marketing.createCampaign(company, null, new CreateCampaignRequest("News", null, null, "News", "<p>Fresh bread</p>", null, null, at, null, null, null)).id();
    }

    private List<String> launch(TenantId company) {
        UUID c = campaign(company, null);
        marketing.launchCampaign(company, c);
        return queued(c);
    }

    private List<String> queued(UUID campaign) {
        return jdbc.queryForList("SELECT to_email FROM mkt_send_queue WHERE campaign_id = ? AND status = 'PENDING' ORDER BY to_email = '" + THABO + "', to_email = 'new@example.com', to_email", String.class, campaign);
    }

    private int count(String sql, Object... args) { return jdbc.queryForObject(sql, Integer.class, args); }
}
