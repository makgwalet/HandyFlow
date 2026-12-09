package za.co.handyflow.platform.auditpractice.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The audit firm's register: firm profile, offices, staff, clients with their legal entities and contacts. Every query is limited to the firm (tenant). */
@Service
@RequiredArgsConstructor
public class AuditPracticeService {

    public record Firm(String name, String registrationNo, String professionalBodyNo, String address, String email, String phone) {}
    public record Office(UUID id, String name, String address, boolean active) {}
    public record Member(UUID id, UUID userId, String userName, String role, UUID officeId, boolean active) {}
    public record ClientRow(UUID id, String name, String registrationNo, String industry, String status, int entityCount) {}
    public record Entity(UUID id, String name, String registrationNo, String entityType, String country, String currency, UUID parentEntityId, boolean active) {}
    public record Contact(UUID id, String name, String email, String phone, String jobTitle, boolean primary) {}
    public record ClientDetail(UUID id, String name, String registrationNo, String industry, String status, String notes, List<Entity> entities, List<Contact> contacts) {}

    public record UserRow(UUID id, String name, String email) {}

    private final JdbcTemplate jdbc;

    // ---- firm ----

    @Transactional(readOnly = true)
    public Firm firm(TenantId t) {
        List<Firm> r = jdbc.query("SELECT name, registration_no, professional_body_no, address, email, phone FROM ap_firms WHERE tenant_id = ?",
                (rs, i) -> new Firm(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6)), t.getValue());
        return r.isEmpty() ? null : r.get(0);
    }

    @Transactional
    public Firm saveFirm(TenantId t, Firm f, UUID by) {
        bad(AuditPracticeRules.nameProblem("firm", f.name(), 200), "FIRM_NAME");
        bad(AuditPracticeRules.emailProblem(f.email()), "EMAIL");
        jdbc.update("INSERT INTO ap_firms (tenant_id, name, registration_no, professional_body_no, address, email, phone, updated_by) VALUES (?,?,?,?,?,?,?,?) "
                        + "ON CONFLICT (tenant_id) DO UPDATE SET name = EXCLUDED.name, registration_no = EXCLUDED.registration_no, professional_body_no = EXCLUDED.professional_body_no, "
                        + "address = EXCLUDED.address, email = EXCLUDED.email, phone = EXCLUDED.phone, updated_by = EXCLUDED.updated_by, updated_at = now()",
                t.getValue(), f.name().trim(), blank(f.registrationNo()), blank(f.professionalBodyNo()), blank(f.address()), blank(f.email()), blank(f.phone()), by);
        return firm(t);
    }

    // ---- offices ----

    @Transactional(readOnly = true)
    public List<Office> offices(TenantId t) {
        return jdbc.query("SELECT id, name, address, active FROM ap_offices WHERE tenant_id = ? ORDER BY lower(name)",
                (rs, i) -> new Office(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getBoolean(4)), t.getValue());
    }

    @Transactional
    public Office createOffice(TenantId t, String name, String address) {
        bad(AuditPracticeRules.nameProblem("office", name, 120), "OFFICE_NAME");
        UUID id = UUID.randomUUID();
        unique(() -> jdbc.update("INSERT INTO ap_offices (id, tenant_id, name, address) VALUES (?,?,?,?)", id, t.getValue(), name.trim(), blank(address)), "An office with that name already exists");
        return office(t, id);
    }

    @Transactional
    public Office updateOffice(TenantId t, UUID id, String name, String address, boolean active) {
        office(t, id);
        bad(AuditPracticeRules.nameProblem("office", name, 120), "OFFICE_NAME");
        unique(() -> jdbc.update("UPDATE ap_offices SET name = ?, address = ?, active = ? WHERE tenant_id = ? AND id = ?", name.trim(), blank(address), active, t.getValue(), id),
                "An office with that name already exists");
        return office(t, id);
    }

    private Office office(TenantId t, UUID id) {
        return offices(t).stream().filter(o -> o.id().equals(id)).findFirst().orElseThrow(() -> new ResourceNotFoundException("Office", id.toString()));
    }

    // ---- staff ----

    @Transactional(readOnly = true)
    public List<Member> members(TenantId t) {
        return jdbc.query("SELECT m.id, m.user_id, trim(coalesce(u.first_name,'') || ' ' || coalesce(u.last_name,'')), m.role, m.office_id, m.active "
                        + "FROM ap_members m LEFT JOIN users u ON u.id = m.user_id WHERE m.tenant_id = ? ORDER BY m.active DESC, 3, m.role",
                (rs, i) -> new Member(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getObject(5, UUID.class), rs.getBoolean(6)), t.getValue());
    }

    /** Gives a member of this firm (a user of the same business) a firm role. */
    @Transactional
    public Member addMember(TenantId t, UUID userId, String role, UUID officeId, UUID by) {
        bad(AuditPracticeRules.roleProblem(role), "ROLE");
        Integer inFirm = jdbc.queryForObject("SELECT COUNT(*) FROM users WHERE id = ? AND tenant_id = ?", Integer.class, userId, t.getValue());
        if (inFirm == null || inFirm == 0) throw new ResourceNotFoundException("User", String.valueOf(userId));
        if (officeId != null) office(t, officeId);
        UUID id = UUID.randomUUID();
        unique(() -> jdbc.update("INSERT INTO ap_members (id, tenant_id, user_id, role, office_id, added_by) VALUES (?,?,?,?,?,?)", id, t.getValue(), userId, role, officeId, by),
                "That person already has this role");
        return members(t).stream().filter(m -> m.id().equals(id)).findFirst().orElseThrow();
    }

    @Transactional
    public void setMemberActive(TenantId t, UUID memberId, boolean active) {
        int n = jdbc.update("UPDATE ap_members SET active = ? WHERE tenant_id = ? AND id = ?", active, t.getValue(), memberId);
        if (n == 0) throw new ResourceNotFoundException("Member", memberId.toString());
    }

    /** People of this business who can be given a firm role. */
    @Transactional(readOnly = true)
    public List<UserRow> users(TenantId t) {
        return jdbc.query("SELECT id, trim(coalesce(first_name,'') || ' ' || coalesce(last_name,'')), email FROM users WHERE tenant_id = ? ORDER BY 2",
                (rs, i) -> new UserRow(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)), t.getValue());
    }

    // ---- clients ----

    @Transactional(readOnly = true)
    public List<ClientRow> clients(TenantId t) {
        return jdbc.query("SELECT c.id, c.name, c.registration_no, c.industry, c.status, "
                        + "(SELECT COUNT(*) FROM ap_client_entities e WHERE e.client_id = c.id AND e.active) FROM ap_clients c WHERE c.tenant_id = ? ORDER BY lower(c.name)",
                (rs, i) -> new ClientRow(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getInt(6)), t.getValue());
    }

    @Transactional
    public ClientDetail createClient(TenantId t, String name, String registrationNo, String industry, String notes, UUID by) {
        bad(AuditPracticeRules.nameProblem("client", name, 200), "CLIENT_NAME");
        UUID id = UUID.randomUUID();
        unique(() -> jdbc.update("INSERT INTO ap_clients (id, tenant_id, name, registration_no, industry, notes, created_by) VALUES (?,?,?,?,?,?,?)",
                id, t.getValue(), name.trim(), blank(registrationNo), blank(industry), blank(notes), by), "A client with that name already exists");
        return client(t, id);
    }

    @Transactional
    public ClientDetail updateClient(TenantId t, UUID id, String name, String registrationNo, String industry, String status, String notes) {
        client(t, id);
        bad(AuditPracticeRules.nameProblem("client", name, 200), "CLIENT_NAME");
        if (!"ACTIVE".equals(status) && !"INACTIVE".equals(status)) throw new HandyFlowException("Status must be ACTIVE or INACTIVE", HttpStatus.BAD_REQUEST, "STATUS");
        unique(() -> jdbc.update("UPDATE ap_clients SET name = ?, registration_no = ?, industry = ?, status = ?, notes = ? WHERE tenant_id = ? AND id = ?",
                name.trim(), blank(registrationNo), blank(industry), status, blank(notes), t.getValue(), id), "A client with that name already exists");
        return client(t, id);
    }

    @Transactional(readOnly = true)
    public ClientDetail client(TenantId t, UUID id) {
        List<ClientDetail> r = jdbc.query("SELECT id, name, registration_no, industry, status, notes FROM ap_clients WHERE tenant_id = ? AND id = ?",
                (rs, i) -> new ClientDetail(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), List.of(), List.of()), t.getValue(), id);
        if (r.isEmpty()) throw new ResourceNotFoundException("AuditClient", id.toString());
        ClientDetail c = r.get(0);
        return new ClientDetail(c.id(), c.name(), c.registrationNo(), c.industry(), c.status(), c.notes(), entities(t, id), contacts(t, id));
    }

    // ---- entities ----

    private List<Entity> entities(TenantId t, UUID clientId) {
        return jdbc.query("SELECT id, name, registration_no, entity_type, country, currency, parent_entity_id, active FROM ap_client_entities WHERE tenant_id = ? AND client_id = ? ORDER BY lower(name)",
                (rs, i) -> new Entity(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getObject(7, UUID.class), rs.getBoolean(8)),
                t.getValue(), clientId);
    }

    @Transactional
    public ClientDetail addEntity(TenantId t, UUID clientId, Entity e) {
        client(t, clientId);
        checkEntity(e);
        UUID id = UUID.randomUUID();
        bad(AuditPracticeRules.parentProblem(id, e.parentEntityId(), parentMap(t, clientId)), "PARENT");
        unique(() -> jdbc.update("INSERT INTO ap_client_entities (id, tenant_id, client_id, name, registration_no, entity_type, country, currency, parent_entity_id) VALUES (?,?,?,?,?,?,?,?,?)",
                id, t.getValue(), clientId, e.name().trim(), blank(e.registrationNo()), e.entityType(), upper(e.country(), "ZA"), upper(e.currency(), "ZAR"), e.parentEntityId()),
                "That client already has an entity with that name");
        return client(t, clientId);
    }

    @Transactional
    public ClientDetail updateEntity(TenantId t, UUID entityId, Entity e) {
        UUID clientId = jdbc.query("SELECT client_id FROM ap_client_entities WHERE tenant_id = ? AND id = ?", (rs, i) -> rs.getObject(1, UUID.class), t.getValue(), entityId)
                .stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("Entity", entityId.toString()));
        checkEntity(e);
        bad(AuditPracticeRules.parentProblem(entityId, e.parentEntityId(), parentMap(t, clientId)), "PARENT");
        unique(() -> jdbc.update("UPDATE ap_client_entities SET name = ?, registration_no = ?, entity_type = ?, country = ?, currency = ?, parent_entity_id = ?, active = ? WHERE tenant_id = ? AND id = ?",
                e.name().trim(), blank(e.registrationNo()), e.entityType(), upper(e.country(), "ZA"), upper(e.currency(), "ZAR"), e.parentEntityId(), e.active(), t.getValue(), entityId),
                "That client already has an entity with that name");
        return client(t, clientId);
    }

    private void checkEntity(Entity e) {
        bad(AuditPracticeRules.nameProblem("entity", e.name(), 200), "ENTITY_NAME");
        bad(AuditPracticeRules.entityTypeProblem(e.entityType()), "ENTITY_TYPE");
        bad(AuditPracticeRules.currencyProblem(upper(e.currency(), "ZAR")), "CURRENCY");
        if (!upper(e.country(), "ZA").matches("[A-Z]{2}")) throw new HandyFlowException("Country must be a two-letter code such as ZA", HttpStatus.BAD_REQUEST, "COUNTRY");
    }

    private Map<UUID, UUID> parentMap(TenantId t, UUID clientId) {
        Map<UUID, UUID> m = new HashMap<>();
        for (Entity e : entities(t, clientId)) m.put(e.id(), e.parentEntityId());
        return m;
    }

    // ---- contacts ----

    private List<Contact> contacts(TenantId t, UUID clientId) {
        return jdbc.query("SELECT id, name, email, phone, job_title, is_primary FROM ap_client_contacts WHERE tenant_id = ? AND client_id = ? ORDER BY is_primary DESC, lower(name)",
                (rs, i) -> new Contact(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getBoolean(6)), t.getValue(), clientId);
    }

    /** Adds a contact. Making one primary quietly un-sets the earlier primary, so a client has at most one. */
    @Transactional
    public ClientDetail addContact(TenantId t, UUID clientId, Contact c) {
        client(t, clientId);
        checkContact(c);
        if (c.primary()) jdbc.update("UPDATE ap_client_contacts SET is_primary = FALSE WHERE tenant_id = ? AND client_id = ?", t.getValue(), clientId);
        jdbc.update("INSERT INTO ap_client_contacts (tenant_id, client_id, name, email, phone, job_title, is_primary) VALUES (?,?,?,?,?,?,?)",
                t.getValue(), clientId, c.name().trim(), blank(c.email()), blank(c.phone()), blank(c.jobTitle()), c.primary());
        return client(t, clientId);
    }

    @Transactional
    public ClientDetail updateContact(TenantId t, UUID contactId, Contact c) {
        UUID clientId = jdbc.query("SELECT client_id FROM ap_client_contacts WHERE tenant_id = ? AND id = ?", (rs, i) -> rs.getObject(1, UUID.class), t.getValue(), contactId)
                .stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("Contact", contactId.toString()));
        checkContact(c);
        if (c.primary()) jdbc.update("UPDATE ap_client_contacts SET is_primary = FALSE WHERE tenant_id = ? AND client_id = ? AND id <> ?", t.getValue(), clientId, contactId);
        jdbc.update("UPDATE ap_client_contacts SET name = ?, email = ?, phone = ?, job_title = ?, is_primary = ? WHERE tenant_id = ? AND id = ?",
                c.name().trim(), blank(c.email()), blank(c.phone()), blank(c.jobTitle()), c.primary(), t.getValue(), contactId);
        return client(t, clientId);
    }

    private void checkContact(Contact c) {
        bad(AuditPracticeRules.nameProblem("contact", c.name(), 200), "CONTACT_NAME");
        bad(AuditPracticeRules.emailProblem(c.email()), "EMAIL");
    }

    // ---- helpers ----

    private static void bad(String problem, String code) {
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, code);
    }

    private static void unique(Runnable write, String message) {
        try { write.run(); } catch (DataIntegrityViolationException e) { throw new HandyFlowException(message, HttpStatus.CONFLICT, "ALREADY_EXISTS"); }
    }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }

    private static String upper(String s, String dflt) { return s == null || s.isBlank() ? dflt : s.trim().toUpperCase(); }
}
