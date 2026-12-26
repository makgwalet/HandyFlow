package za.co.handyflow.platform.identity.onboarding;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.LegalPublishing;

import java.time.Instant;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * The terms and the privacy policy by version, and who accepted which version when. A published version is never changed (the database refuses it), so an
 * acceptance always points at the words that the person saw. Version 0 is a placeholder: it is recorded at sign-up, and everyone is asked to accept the
 * first real version once HandyFlow publishes it.
 */
@Service
@RequiredArgsConstructor
public class LegalDocuments implements LegalPublishing {

    public enum Source { REGISTRATION, INVITATION, PROMPT }

    public record Document(UUID id, String type, int version, String title, String body, boolean placeholder, Instant publishedAt) {}

    private static final String CURRENT = "SELECT DISTINCT ON (doc_type) id, doc_type, version, title, body, placeholder, published_at FROM legal_documents ORDER BY doc_type DESC, version DESC";

    private final JdbcTemplate jdbc;

    /** The newest version of each, terms first. The same for everyone. */
    @Transactional(readOnly = true)
    public List<Document> current() {
        return jdbc.query(CURRENT, (rs, i) -> new Document(rs.getObject("id", UUID.class), rs.getString("doc_type"), rs.getInt("version"), rs.getString("title"), rs.getString("body"),
                rs.getBoolean("placeholder"), rs.getTimestamp("published_at").toInstant()));
    }

    /** What this person still has to accept: the current real versions they have not accepted. */
    @Transactional(readOnly = true)
    public List<Document> pending(UUID userId) {
        Set<UUID> accepted = new HashSet<>(jdbc.queryForList("SELECT document_id FROM legal_acceptances WHERE user_id = ?", UUID.class, userId));
        return current().stream().filter(d -> !d.placeholder() && !accepted.contains(d.id())).toList();
    }

    /** Refuses unless the ids are exactly the versions that are current now. Someone may have had the page open while a new version came out. */
    public void requireCurrent(Collection<UUID> documentIds) {
        Set<UUID> given = documentIds == null ? Set.of() : new HashSet<>(documentIds);
        List<Document> current = current();
        if (given.isEmpty()) throw new HandyFlowException("Please accept the terms and the privacy policy.", HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED");
        if (!given.containsAll(current.stream().map(Document::id).toList()))
            throw new HandyFlowException("The terms or the privacy policy have changed. Please read the new version and accept it.", HttpStatus.CONFLICT, "VERSION_CONFLICT");
    }

    /** Records an acceptance once per person and version; the first time stays. The time is the database's. */
    @Transactional
    public void accept(UUID tenantId, UUID userId, Collection<UUID> documentIds, Source source, String ip) {
        requireCurrentIds(documentIds);
        for (UUID id : new HashSet<>(documentIds))
            jdbc.update("""
                    INSERT INTO legal_acceptances (tenant_id, user_id, document_id, doc_type, version, source, ip_address)
                    SELECT ?, ?, d.id, d.doc_type, d.version, ?, ? FROM legal_documents d WHERE d.id = ? ON CONFLICT (user_id, document_id) DO NOTHING
                    """, tenantId, userId, source.name(), ip, id);
    }

    private void requireCurrentIds(Collection<UUID> ids) {
        List<UUID> current = current().stream().map(Document::id).toList();
        if (ids == null || ids.isEmpty() || !current.containsAll(ids))
            throw new HandyFlowException("That is not the current version. Please load the page again.", HttpStatus.CONFLICT, "VERSION_CONFLICT");
    }

    @Override
    @Transactional(readOnly = true)
    public List<Version> versions() {
        return jdbc.query("""
                SELECT d.doc_type, d.version, d.title, d.body, d.placeholder, d.published_at, (SELECT count(*) FROM legal_acceptances a WHERE a.document_id = d.id) AS accepted
                  FROM legal_documents d ORDER BY d.doc_type DESC, d.version DESC
                """, (rs, i) -> new Version(rs.getString("doc_type"), rs.getInt("version"), rs.getString("title"), rs.getString("body"), rs.getBoolean("placeholder"), rs.getTimestamp("published_at").toInstant(), rs.getLong("accepted")));
    }

    @Override
    @Transactional
    public Version publish(String type, String title, String body, UUID adminId) {
        if (!Set.of("TERMS", "PRIVACY").contains(type)) throw invalid("Choose the terms or the privacy policy.");
        if (title == null || title.isBlank() || title.length() > 120) throw invalid("Give the document a title of at most 120 characters.");
        if (body == null || body.strip().length() < 200) throw invalid("This is too short to be the whole document.");
        jdbc.queryForList("SELECT pg_advisory_xact_lock(hashtext('legal_documents:' || ?))::text", type);   // two people at once get two versions
        jdbc.update("INSERT INTO legal_documents (doc_type, version, title, body, published_by) SELECT ?, COALESCE(MAX(version), 0) + 1, ?, ?, ? FROM legal_documents WHERE doc_type = ?", type, title.strip(), body.strip(), adminId, type);
        return versions().stream().filter(v -> v.type().equals(type)).findFirst().orElseThrow();
    }

    private static HandyFlowException invalid(String message) { return new HandyFlowException(message, HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED"); }
}
