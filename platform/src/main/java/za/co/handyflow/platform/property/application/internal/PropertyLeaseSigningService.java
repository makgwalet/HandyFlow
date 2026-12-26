package za.co.handyflow.platform.property.application.internal;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.property.application.document.LeaseDocBuilder.LeaseContent;
import za.co.handyflow.platform.property.application.document.LeaseDocBuilder.SignerView;
import za.co.handyflow.platform.property.application.document.LeaseDocBuilder.Term;
import za.co.handyflow.platform.property.application.document.PropertyDocFormat;
import za.co.handyflow.platform.property.domain.model.LeaseSigningRules;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.FileStorageService;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.SmsService;
import za.co.handyflow.platform.shared.TenantId;

import java.io.IOException;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * Lease signing (PR-16). The landlord (the property's owner) signs first, then the tenant, each with an SMS one-time code and a drawn signature.
 * Links are random tokens stored as hashes only; a resend revokes the old link. The executed PDF is stored once with its SHA-256 and never changed
 * (the database refuses it); an amendment is a new version. Every step is written to lease_signing_events. This is simple electronic signing.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PropertyLeaseSigningService {

    private final JdbcTemplate jdbc;
    private final PropertyDocumentService docs;
    private final FileStorageService storage;
    private final EmailService email;
    private final SmsService sms;
    private final LeaseHistory history;
    private final ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();

    @Value("${contracting.signing.base-url:http://localhost:5173}")
    private String baseUrl;
    @Value("${contracting.signing.secret}")
    private String pepper;

    // ── What the screens get ────────────────────────────────────────────────

    public record SignerRow(String role, String name, String email, String phone, String status, Instant invitedAt, Instant signedAt) {}
    public record EventRow(String event, String detail, String signer, Instant at) {}
    public record DocRow(UUID id, int version, String kind, String status, String title, String contentHash, Instant executedAt, String executedPdfHash, String amendmentNote, Instant createdAt) {}
    public record SigningView(DocRow current, List<SignerRow> signers, List<DocRow> versions, List<EventRow> events, boolean termsReady, boolean ownerReady) {}
    public record SignView(String role, String signerName, String unitLabel, String title, int version, String kind, String number, String amendmentNote, List<Term> terms,
                           String clauses, String contentHash, String phoneMasked, String status, String problem) {}
    public record Submitted(boolean allSigned, UUID leaseId, UUID tenantId) {}

    // ── Staff: prepare, invite, void ────────────────────────────────────────

    private record LeaseInfo(UUID id, String status, String lessee, String email, String phone, LocalDate start, LocalDate end, BigDecimal rent, BigDecimal deposit, int payDay,
                             BigDecimal escalation, String vat, String unit, UUID ownerId) {}

    private LeaseInfo lease(TenantId t, UUID leaseId) {
        var r = jdbc.query("""
                SELECT l.id, l.status, l.lessee_name, l.lessee_email, l.lessee_phone, l.start_date, l.end_date, l.monthly_rent, l.deposit_amount, l.payment_day,
                       l.escalation_rate, l.vat_treatment, (p.name || ' / ' || u.unit_number), p.owner_id
                  FROM leases l JOIN units u ON u.id = l.unit_id JOIN properties p ON p.id = u.property_id
                 WHERE l.id = ? AND l.tenant_id = ? AND l.deleted_at IS NULL
                """, (rs, i) -> new LeaseInfo((UUID) rs.getObject(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getDate(6).toLocalDate(),
                rs.getDate(7) == null ? null : rs.getDate(7).toLocalDate(), rs.getBigDecimal(8), rs.getBigDecimal(9), rs.getInt(10), rs.getBigDecimal(11), rs.getString(12), rs.getString(13),
                (UUID) rs.getObject(14)), leaseId, t.getValue());
        if (r.isEmpty()) throw new ResourceNotFoundException("Lease", leaseId.toString());
        return r.get(0);
    }

    private String termsText(TenantId t) {
        var r = jdbc.queryForList("SELECT lease_terms_text FROM property_settings WHERE tenant_id = ?", String.class, t.getValue());
        return r.isEmpty() || r.get(0) == null ? "" : r.get(0).strip();
    }

    @Transactional(readOnly = true)
    public String leaseTerms(TenantId t) { return termsText(t); }

    @Transactional
    public void saveLeaseTerms(TenantId t, String text) {
        jdbc.update("INSERT INTO property_settings (tenant_id, lease_terms_text) VALUES (?, ?) ON CONFLICT (tenant_id) DO UPDATE SET lease_terms_text = EXCLUDED.lease_terms_text",
                t.getValue(), text == null || text.isBlank() ? null : text.strip());
    }

    @Transactional
    public SigningView prepare(TenantId t, UUID leaseId, String amendmentNote, UUID user) {
        LeaseInfo l = lease(t, leaseId);
        if (List.of("TERMINATED", "EXPIRED", "CANCELLED").contains(l.status())) throw bad("This lease has ended, so it cannot be signed.", "LEASE_ENDED");
        if (List.of("SIGNED", "SCHEDULED").contains(l.status())) throw bad("This lease is already signed. Make an amendment once it is active.", "LEASE_SIGNED");
        String clauses = termsText(t);
        if (clauses.isBlank()) throw bad("Add your lease terms in Settings first. They are printed in every lease document.", "NO_TERMS");
        var owner = jdbc.query("SELECT name, email, phone, address FROM property_owners WHERE id = ? AND tenant_id = ?",
                (rs, i) -> new String[]{rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4)}, l.ownerId(), t.getValue());
        if (l.ownerId() == null || owner.isEmpty()) throw bad("Assign an owner to this property first. The owner signs as the landlord.", "NO_OWNER");
        if (isBlank(owner.get(0)[1]) || isBlank(owner.get(0)[2])) throw bad("The owner needs an email address and a cell number to sign.", "OWNER_CONTACT");
        if (isBlank(l.email()) || isBlank(l.phone())) throw bad("The tenant needs an email address and a cell number to sign.", "TENANT_CONTACT");

        // Any document that is still open is withdrawn; a signed one stays.
        for (UUID open : jdbc.queryForList("SELECT id FROM lease_documents WHERE lease_id = ? AND tenant_id = ? AND status IN ('DRAFT','SENT')", UUID.class, leaseId, t.getValue()))
            voidDocument(t, open, "Replaced by a new version", user);
        Integer last = jdbc.queryForObject("SELECT COALESCE(max(version), 0) FROM lease_documents WHERE lease_id = ?", Integer.class, leaseId);
        int version = (last == null ? 0 : last) + 1;
        Integer executed = jdbc.queryForObject("SELECT count(*) FROM lease_documents WHERE lease_id = ? AND status IN ('EXECUTED','SUPERSEDED')", Integer.class, leaseId);
        String kind = executed != null && executed > 0 ? "AMENDMENT" : "LEASE";
        if ("AMENDMENT".equals(kind) && isBlank(amendmentNote)) throw bad("Say what this amendment changes.", "NO_AMENDMENT_NOTE");

        List<Term> terms = List.of(
                new Term("Unit", l.unit()), new Term("Starts", PropertyDocFormat.longDate(l.start())),
                new Term("Ends", l.end() == null ? "Month to month" : PropertyDocFormat.longDate(l.end())),
                new Term("Monthly rent", PropertyDocFormat.money(l.rent()) + ("STANDARD".equals(l.vat()) ? " plus VAT" : " (no VAT)")),
                new Term("Rent due on", "day " + l.payDay() + " of each month"),
                new Term("Yearly increase", l.escalation() == null || l.escalation().signum() == 0 ? "None agreed" : l.escalation().stripTrailingZeros().toPlainString() + "%"),
                new Term("Deposit", PropertyDocFormat.money(l.deposit())));
        String number = "L-" + l.id().toString().replace("-", "").substring(0, 6).toUpperCase() + "-v" + version;
        LeaseContent c = new LeaseContent(kind, version, number, isBlank(amendmentNote) ? null : amendmentNote.strip(), owner.get(0)[0], contact(owner.get(0)[3], owner.get(0)[1]),
                l.lessee(), contact(null, l.email()), l.unit(), terms, clauses);
        String json = toJson(c);
        UUID docId = UUID.randomUUID();
        jdbc.update("INSERT INTO lease_documents (id, tenant_id, lease_id, version, kind, title, content, content_hash, amendment_note, created_by) VALUES (?,?,?,?,?,?,?,?,?,?)",
                docId, t.getValue(), leaseId, version, kind, ("AMENDMENT".equals(kind) ? "Lease amendment " : "Lease agreement ") + l.unit(), json, LeaseSigningRules.sha256(json),
                c.amendmentNote(), user);
        jdbc.update("INSERT INTO lease_signers (tenant_id, document_id, role, sort_order, name, email, phone) VALUES (?,?,?,?,?,?,?)", t.getValue(), docId, "LANDLORD", 1, owner.get(0)[0], owner.get(0)[1], owner.get(0)[2]);
        jdbc.update("INSERT INTO lease_signers (tenant_id, document_id, role, sort_order, name, email, phone) VALUES (?,?,?,?,?,?,?)", t.getValue(), docId, "TENANT", 2, l.lessee(), l.email(), l.phone());
        event(t, docId, null, "PREPARED", "Version " + version + " (" + kind + ")", null, null);
        return view(t, leaseId);
    }

    @Transactional
    public SigningView invite(TenantId t, UUID leaseId, UUID user) {
        LeaseInfo l = lease(t, leaseId);
        if (List.of("DRAFT", "UNDER_REVIEW").contains(l.status())) throw bad("The lease must be approved for signing first.", "NOT_APPROVED");
        UUID docId = openDocument(t, leaseId);
        sendInvite(t, docId, l.unit());
        return view(t, leaseId);
    }

    /** Invites the next person who has not signed: revokes their old link, makes a new one, and emails it. */
    private void sendInvite(TenantId t, UUID docId, String unit) {
        var next = jdbc.query("SELECT id, role, name, email, token_hash FROM lease_signers WHERE document_id = ? AND status <> 'SIGNED' ORDER BY sort_order LIMIT 1",
                (rs, i) -> new String[]{rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5)}, docId);
        if (next.isEmpty()) throw bad("Everyone has already signed.", "ALL_SIGNED");
        String[] s = next.get(0);
        if (s[4] != null) event(t, docId, UUID.fromString(s[0]), "REVOKED", "Earlier link replaced", null, null);
        String token = LeaseSigningRules.newToken();
        jdbc.update("UPDATE lease_signers SET token_hash = ?, token_expires_at = ?, status = 'INVITED', invited_at = now(), otp_hash = NULL, otp_expires_at = NULL, otp_attempts = 0, otp_sent_count = 0 WHERE id = ?",
                LeaseSigningRules.tokenHash(token), Timestamp.from(Instant.now().plus(LeaseSigningRules.LINK_DAYS, ChronoUnit.DAYS)), UUID.fromString(s[0]));
        jdbc.update("UPDATE lease_documents SET status = 'SENT' WHERE id = ? AND status = 'DRAFT'", docId);
        event(t, docId, UUID.fromString(s[0]), "INVITED", s[1], null, null);
        String link = baseUrl + "/sign/property/" + token;
        String body = "<p>Hello " + esc(s[2]) + ",</p><p>Please read and sign the lease for <b>" + esc(unit) + "</b>. You will get a one-time code on your cell phone to confirm it is you, and you sign by drawing your signature.</p>"
                + "<p><a href=\"" + link + "\">Open the lease to sign</a></p><p>The link works for " + LeaseSigningRules.LINK_DAYS + " days and for you only. If you did not expect this, ignore this email.</p>";
        try { email.send(s[3], "Please sign your lease for " + unit, body); }
        catch (Exception e) { log.error("[Property] Signing email failed doc={}: {}", docId, e.getMessage(), e); }
    }

    @Transactional
    public SigningView voidOpen(TenantId t, UUID leaseId, String reason, UUID user) {
        UUID docId = openDocument(t, leaseId);
        voidDocument(t, docId, reason == null || reason.isBlank() ? "Withdrawn" : reason.strip(), user);
        return view(t, leaseId);
    }

    /** Withdraws an open document: its links stop working. Used by staff, a new version, and the lifecycle when a lease is sent back. */
    @Transactional
    public void voidDocument(TenantId t, UUID docId, String reason, UUID user) {
        jdbc.update("UPDATE lease_signers SET token_hash = NULL, token_expires_at = NULL, otp_hash = NULL, otp_expires_at = NULL, status = CASE WHEN status = 'SIGNED' THEN status ELSE 'PENDING' END WHERE document_id = ?", docId);
        int n = jdbc.update("UPDATE lease_documents SET status = 'VOID' WHERE id = ? AND tenant_id = ? AND status IN ('DRAFT','SENT')", docId, t.getValue());
        if (n > 0) event(t, docId, null, "VOIDED", reason, null, null);
    }

    private UUID openDocument(TenantId t, UUID leaseId) {
        var r = jdbc.queryForList("SELECT id FROM lease_documents WHERE lease_id = ? AND tenant_id = ? AND status IN ('DRAFT','SENT') ORDER BY version DESC LIMIT 1", UUID.class, leaseId, t.getValue());
        if (r.isEmpty()) throw bad("Prepare the lease document first.", "NO_DOCUMENT");
        return r.get(0);
    }

    @Transactional(readOnly = true)
    public SigningView view(TenantId t, UUID leaseId) {
        LeaseInfo l = lease(t, leaseId);
        List<DocRow> versions = jdbc.query("SELECT id, version, kind, status, title, content_hash, executed_at, executed_pdf_hash, amendment_note, created_at FROM lease_documents WHERE lease_id = ? AND tenant_id = ? ORDER BY version DESC",
                (rs, i) -> new DocRow((UUID) rs.getObject(1), rs.getInt(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), inst(rs.getTimestamp(7)), rs.getString(8), rs.getString(9),
                        rs.getTimestamp(10).toInstant()), leaseId, t.getValue());
        DocRow current = versions.stream().filter(d -> !"VOID".equals(d.status())).findFirst().orElse(null);
        List<SignerRow> signers = List.of();
        List<EventRow> events = List.of();
        if (current != null) {
            signers = jdbc.query("SELECT role, name, email, phone, status, invited_at, signed_at FROM lease_signers WHERE document_id = ? ORDER BY sort_order",
                    (rs, i) -> new SignerRow(rs.getString(1), rs.getString(2), rs.getString(3), mask(rs.getString(4)), rs.getString(5), inst(rs.getTimestamp(6)), inst(rs.getTimestamp(7))), current.id());
            events = jdbc.query("SELECT e.event, e.detail, s.role, e.created_at FROM lease_signing_events e LEFT JOIN lease_signers s ON s.id = e.signer_id WHERE e.document_id = ? ORDER BY e.created_at, e.id",
                    (rs, i) -> new EventRow(rs.getString(1), rs.getString(2), rs.getString(3), rs.getTimestamp(4).toInstant()), current.id());
        }
        boolean owner = l.ownerId() != null;
        return new SigningView(current, signers, versions, events, !termsText(t).isBlank(), owner);
    }

    @Transactional(readOnly = true)
    public byte[] previewPdf(TenantId t, UUID docId) {
        return render(t, docId, false);
    }

    /** The stored executed PDF, checked against its hash before it is handed out. */
    @Transactional(readOnly = true)
    public byte[] executedPdf(TenantId t, UUID leaseId, Integer version) {
        var r = jdbc.query("SELECT executed_pdf_key, executed_pdf_hash FROM lease_documents WHERE lease_id = ? AND tenant_id = ? AND executed_pdf_key IS NOT NULL AND (?::int IS NULL OR version = ?) ORDER BY version DESC LIMIT 1",
                (rs, i) -> new String[]{rs.getString(1), rs.getString(2)}, leaseId, t.getValue(), version, version);
        if (r.isEmpty()) throw new ResourceNotFoundException("Signed lease", leaseId.toString());
        try {
            byte[] bytes = storage.retrieve(r.get(0)[0]);
            if (!LeaseSigningRules.sha256(bytes).equals(r.get(0)[1]))
                throw new HandyFlowException("The stored lease failed its integrity check. Do not rely on it; contact support.", HttpStatus.INTERNAL_SERVER_ERROR, "LEASE_INTEGRITY");
            return bytes;
        } catch (IOException e) { throw new HandyFlowException("The signed lease could not be read.", HttpStatus.INTERNAL_SERVER_ERROR, "LEASE_READ"); }
    }

    // ── Signer: the link ────────────────────────────────────────────────────

    private record Signer(UUID id, UUID tenantId, UUID docId, UUID leaseId, String role, String name, String phone, String status, Instant tokenExpires, String otpHash, Instant otpExpires,
                          int otpAttempts, int otpSent, String docStatus) {}

    private Optional<Signer> byToken(String token) {
        if (token == null || token.length() < 20 || token.length() > 100) return Optional.empty();
        var r = jdbc.query("""
                SELECT s.id, s.tenant_id, s.document_id, d.lease_id, s.role, s.name, s.phone, s.status, s.token_expires_at, s.otp_hash, s.otp_expires_at, s.otp_attempts, s.otp_sent_count, d.status
                  FROM lease_signers s JOIN lease_documents d ON d.id = s.document_id WHERE s.token_hash = ?
                """, (rs, i) -> new Signer((UUID) rs.getObject(1), (UUID) rs.getObject(2), (UUID) rs.getObject(3), (UUID) rs.getObject(4), rs.getString(5), rs.getString(6), rs.getString(7),
                rs.getString(8), inst(rs.getTimestamp(9)), rs.getString(10), inst(rs.getTimestamp(11)), rs.getInt(12), rs.getInt(13), rs.getString(14)), LeaseSigningRules.tokenHash(token));
        return r.stream().findFirst();
    }

    private Signer require(String token) {
        Signer s = byToken(token).orElseThrow(() -> bad("This signing link is not valid. Ask for a new one.", "LINK_INVALID"));
        String p = "SENT".equals(s.docStatus()) ? LeaseSigningRules.linkProblem(s.status(), s.tokenExpires(), Instant.now()) : "This lease is no longer waiting for your signature.";
        if (p != null) throw bad(p, "LINK_INVALID");
        return s;
    }

    @Transactional
    public SignView open(String token, String ip, String agent) {
        Signer s = require(token);
        var d = jdbc.queryForMap("SELECT version, kind, content, content_hash, amendment_note FROM lease_documents WHERE id = ?", s.docId());
        LeaseContent c = fromJson((String) d.get("content"));
        event(TenantId.of(s.tenantId()), s.docId(), s.id(), "VIEWED", null, ip, agent);
        return new SignView(s.role(), s.name(), c.unitLabel(), "AMENDMENT".equals(c.kind()) ? "Lease amendment" : "Lease agreement", c.version(), c.kind(), c.number(), c.amendmentNote(), c.terms(), c.clauses(),
                (String) d.get("content_hash"), mask(s.phone()), s.status(), null);
    }

    @Transactional(readOnly = true)
    public byte[] pdfFor(String token) {
        Signer s = require(token);
        return render(TenantId.of(s.tenantId()), s.docId(), false);
    }

    @Transactional
    public String requestOtp(String token, String ip, String agent) {
        Signer s = require(token);
        if (isBlank(s.phone())) throw bad("There is no cell number on file for you. Ask the sender to add it.", "NO_PHONE");
        if (s.otpSent() >= LeaseSigningRules.OTP_MAX_SENDS) throw bad("Too many codes were sent. Ask for a new signing link.", "OTP_LIMIT");
        String otp = LeaseSigningRules.newOtp();
        jdbc.update("UPDATE lease_signers SET otp_hash = ?, otp_expires_at = ?, otp_attempts = 0, otp_sent_count = otp_sent_count + 1 WHERE id = ?",
                LeaseSigningRules.otpHash(otp, s.id().toString(), pepper), Timestamp.from(Instant.now().plus(LeaseSigningRules.OTP_MINUTES, ChronoUnit.MINUTES)), s.id());
        boolean sent;
        try { sent = sms.send(s.phone(), "Your lease signing code is " + otp + ". It works for " + LeaseSigningRules.OTP_MINUTES + " minutes. Never share it."); }
        catch (Exception e) { sent = false; }
        event(TenantId.of(s.tenantId()), s.docId(), s.id(), "OTP_SENT", sent ? "sent" : "SMS failed", ip, agent);
        if (!sent) throw bad("The code could not be sent. Try again in a minute.", "SMS_FAILED");
        return mask(s.phone());
    }

    /** Signs. Returns whether everyone has now signed so the caller can finish the lease's lifecycle in its own transaction. */
    @Transactional
    public Submitted submit(String token, String otp, String signatureDataUrl, String typedName, boolean agreed, String ip, String agent) {
        Signer s = require(token);
        TenantId t = TenantId.of(s.tenantId());
        jdbc.queryForObject("SELECT id FROM lease_documents WHERE id = ? FOR UPDATE", UUID.class, s.docId());   // two signers at once finish one at a time
        s = require(token);
        if (!agreed) throw bad("Please confirm that you have read and agree to the lease.", "NOT_AGREED");
        String problem = LeaseSigningRules.otpProblem(s.otpHash(), s.otpExpires(), s.otpAttempts(), Instant.now());
        if (problem != null) throw bad(problem, "OTP_PROBLEM");
        if (otp == null || !otp.matches("\\d{6}") || !LeaseSigningRules.constantTimeEquals(LeaseSigningRules.otpHash(otp, s.id().toString(), pepper), s.otpHash())) {
            jdbc.update("UPDATE lease_signers SET otp_attempts = otp_attempts + 1 WHERE id = ?", s.id());
            event(t, s.docId(), s.id(), "OTP_FAILED", "attempt " + (s.otpAttempts() + 1), ip, agent);
            throw bad("That code is not right.", "OTP_WRONG");
        }
        byte[] png = LeaseSigningRules.decodePngDataUrl(signatureDataUrl);
        String sp = LeaseSigningRules.signatureProblem(png);
        if (sp != null) throw bad(sp, "SIGNATURE_PROBLEM");
        String name = isBlank(typedName) ? s.name() : typedName.strip();
        if (name.length() > 200) throw bad("That name is too long.", "NAME");
        int n = jdbc.update("""
                UPDATE lease_signers SET status = 'SIGNED', signed_at = now(), signed_name = ?, signer_ip = ?, signer_agent = ?, signature_png = ?, signature_hash = ?,
                       token_hash = NULL, otp_hash = NULL, otp_expires_at = NULL WHERE id = ? AND status = 'INVITED'
                """, name, trunc(ip, 64), trunc(agent, 400), png, LeaseSigningRules.sha256(png), s.id());
        if (n != 1) throw bad("This lease has already been signed.", "LINK_INVALID");
        event(t, s.docId(), s.id(), "SIGNED", s.role(), ip, agent);

        Integer left = jdbc.queryForObject("SELECT count(*) FROM lease_signers WHERE document_id = ? AND status <> 'SIGNED'", Integer.class, s.docId());
        if (left != null && left > 0) {
            String unit = jdbc.queryForObject("SELECT (p.name || ' / ' || u.unit_number) FROM leases l JOIN units u ON u.id = l.unit_id JOIN properties p ON p.id = u.property_id WHERE l.id = ?", String.class, s.leaseId());
            sendInvite(t, s.docId(), unit);   // the landlord has signed: the tenant is next
            return new Submitted(false, s.leaseId(), s.tenantId());
        }
        finalise(t, s.docId(), s.leaseId());
        return new Submitted(true, s.leaseId(), s.tenantId());
    }

    private void finalise(TenantId t, UUID docId, UUID leaseId) {
        byte[] pdf = render(t, docId, true);
        String hash = LeaseSigningRules.sha256(pdf);
        String key;
        try { key = storage.store("property/" + t.getValue() + "/leases/" + leaseId, "lease-" + docId + ".pdf", "application/pdf", pdf); }
        catch (IOException e) { throw new HandyFlowException("The signed lease could not be stored. Nothing was lost; try again.", HttpStatus.INTERNAL_SERVER_ERROR, "LEASE_STORE"); }
        jdbc.update("UPDATE lease_documents SET status = 'EXECUTED', executed_at = now(), executed_pdf_key = ?, executed_pdf_hash = ? WHERE id = ? AND status = 'SENT'", key, hash, docId);
        jdbc.update("UPDATE lease_documents SET status = 'SUPERSEDED' WHERE lease_id = ? AND status = 'EXECUTED' AND id <> ?", leaseId, docId);
        event(t, docId, null, "EXECUTED", "PDF fingerprint " + hash, null, null);
        for (String[] r : jdbc.query("SELECT name, email FROM lease_signers WHERE document_id = ?", (rs, i) -> new String[]{rs.getString(1), rs.getString(2)}, docId)) {
            if (isBlank(r[1])) continue;
            try { email.sendWithAttachment(r[1], "Your signed lease", "<p>Hello " + esc(r[0]) + ",</p><p>Both parties have signed. Your signed copy is attached. Keep it safe.</p>", "Signed lease.pdf", pdf); }
            catch (Exception e) { log.error("[Property] Signed-copy email failed doc={}: {}", docId, e.getMessage(), e); }
        }
    }

    private byte[] render(TenantId t, UUID docId, boolean executed) {
        var d = jdbc.queryForMap("SELECT content, content_hash FROM lease_documents WHERE id = ? AND tenant_id = ?", docId, t.getValue());
        LeaseContent c = fromJson((String) d.get("content"));
        List<SignerView> views = new ArrayList<>();
        var rows = jdbc.queryForList("SELECT role, name, signed_name, signed_at, signer_ip, signature_png, signature_hash FROM lease_signers WHERE document_id = ? ORDER BY sort_order", docId);
        for (var r : rows) {
            byte[] png = (byte[]) r.get("signature_png");
            String name = r.get("signed_name") != null ? (String) r.get("signed_name") : (String) r.get("name");
            String uri = png == null ? null : "data:image/png;base64," + Base64.getEncoder().encodeToString(png);
            Timestamp at = (Timestamp) r.get("signed_at");
            views.add(new SignerView("LANDLORD".equals(r.get("role")) ? "Landlord" : "Tenant", name, uri,
                    at == null ? null : LeaseSigningRules.evidenceLine(name, at.toInstant(), (String) r.get("signer_ip"), (String) r.get("signature_hash"))));
        }
        return docs.leaseDocumentPdf(t, c, views, (String) d.get("content_hash"), executed);
    }

    // ── Portal and the lifecycle ────────────────────────────────────────────

    @Transactional(readOnly = true)
    public boolean hasExecuted(TenantId t, UUID leaseId) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM lease_documents WHERE lease_id = ? AND tenant_id = ? AND status = 'EXECUTED'", Integer.class, leaseId, t.getValue());
        return n != null && n > 0;
    }

    /** For the tenant portal, which has already checked that this portal user may see this lease. */
    @Transactional(readOnly = true)
    public byte[] executedPdfForPortal(UUID leaseId) {
        UUID tid = jdbc.queryForList("SELECT tenant_id FROM leases WHERE id = ?", UUID.class, leaseId).stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("Lease", leaseId.toString()));
        return executedPdf(TenantId.of(tid), leaseId, null);
    }

    // ── helpers ─────────────────────────────────────────────────────────────

    private void event(TenantId t, UUID docId, UUID signerId, String event, String detail, String ip, String agent) {
        jdbc.update("INSERT INTO lease_signing_events (tenant_id, document_id, signer_id, event, detail, ip, agent) VALUES (?,?,?,?,?,?,?)", t.getValue(), docId, signerId, event, detail, trunc(ip, 64), trunc(agent, 400));
    }
    private String toJson(LeaseContent c) { try { return mapper.writeValueAsString(c); } catch (Exception e) { throw new IllegalStateException(e); } }
    private LeaseContent fromJson(String s) { try { return mapper.readValue(s, LeaseContent.class); } catch (Exception e) { throw new IllegalStateException("The stored lease content could not be read", e); } }
    private static List<String> contact(String address, String email) { List<String> l = new ArrayList<>(); if (!isBlank(address)) l.add(address); if (!isBlank(email)) l.add(email); return l; }
    private static boolean isBlank(String s) { return s == null || s.isBlank(); }
    private static String esc(String s) { return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;"); }
    private static String trunc(String s, int n) { return s == null ? null : s.length() <= n ? s : s.substring(0, n); }
    private static Instant inst(Timestamp ts) { return ts == null ? null : ts.toInstant(); }
    private static String mask(String phone) { return phone == null || phone.length() < 4 ? null : "••••" + phone.substring(phone.length() - 3); }
    private static HandyFlowException bad(String m, String code) { return new HandyFlowException(m, HttpStatus.BAD_REQUEST, code); }
}
