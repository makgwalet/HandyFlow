package za.co.handyflow.platform.contracting.application.internal;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Period;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Print HTML for a contract: letterhead, agreement summary, parties, the terms as signed, an execution page and a
 * certificate of completion. Written for OpenHTMLtoPDF (table layout, CSS 2.1, paged media), so the same HTML also
 * previews correctly in a browser or WeasyPrint.
 *
 * <p>Every value is escaped here except {@link ContractPrint#bodyHtml()} (already sanitised) and the validated colours
 * and data URIs. The legal wording is factual: it says how the contract was signed and where electronic signing has
 * limits under South African law, and never claims that a particular contract is valid or binding.
 */
public final class ContractDocumentHtml {

    private ContractDocumentHtml() {}

    static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm:ss", Locale.ENGLISH).withZone(SAST);
    private static final DateTimeFormatter DATE_SHORT = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.ENGLISH).withZone(SAST);
    private static final String DOT = "•";
    private static final String DASH = "—";

    // ── the document ─────────────────────────────────────────────────────────

    public static String html(ContractPrint p) {
        StringBuilder h = new StringBuilder(32_768);
        h.append("<!DOCTYPE html><html lang=\"en\"><head><meta charset=\"UTF-8\"/>")
         .append("<title>").append(e(p.number() + " " + p.title())).append("</title>")
         .append("<meta name=\"author\" content=\"").append(e(issuerName(p))).append("\"/>")
         .append("<meta name=\"subject\" content=\"").append(e(typeLabel(p.contractType()))).append("\"/>")
         .append("<meta name=\"keywords\" content=\"").append(e(p.number())).append("\"/>")
         .append("<style>").append(css(p)).append("</style></head><body>");

        runningParts(h, p);
        String mark = watermark(p.status());
        if (mark != null) h.append("<div class=\"watermark\">").append(e(mark)).append("</div>");

        letterhead(h, p);
        titleBlock(h, p);
        banner(h, p);
        summary(h, p);
        parties(h, p);
        terms(h, p);
        execution(h, p);
        if (p.sentAt() != null) certificate(h, p);

        h.append("</body></html>");
        return h.toString();
    }

    // ── page furniture ───────────────────────────────────────────────────────

    private static void runningParts(StringBuilder h, ContractPrint p) {
        h.append("<div id=\"hdr\">").append(e(p.title())).append("<span class=\"hdr-no\">  ·  ").append(e(p.number()))
         .append(p.revisionNo() > 1 ? " · Revision " + p.revisionNo() : "").append("</span></div>");

        List<String> f = new ArrayList<>();
        f.add(issuerName(p));
        f.add(p.number());
        if (notBlank(p.bodyHash())) f.add("Fingerprint " + p.bodyHash().substring(0, Math.min(16, p.bodyHash().length())));
        h.append("<div id=\"ftr\">").append(e(String.join("  ·  ", f)));
        if (p.poweredBy()) h.append("<span class=\"pw\">  ·  Prepared with HandyFlow</span>");
        h.append("</div>");
    }

    private static void letterhead(StringBuilder h, ContractPrint p) {
        ContractPrint.Issuer i = p.issuer();
        h.append("<div class=\"bar\"></div><table class=\"lh\"><tr><td class=\"lh-l\">");
        if (p.logoDataUri() != null) {
            h.append("<img class=\"logo\" src=\"").append(p.logoDataUri()).append("\" alt=\"\"/>")
             .append("<div class=\"co\">").append(e(issuerName(p))).append("</div>");
        } else {
            h.append("<div class=\"co-big\">").append(e(issuerName(p))).append("</div>");
        }
        List<String> facts = new ArrayList<>();
        if (i != null && notBlank(i.registrationNumber())) facts.add("Reg. no. " + i.registrationNumber());
        if (i != null && notBlank(i.vatNumber())) facts.add("VAT no. " + i.vatNumber());
        if (i != null && notBlank(i.addressLine())) h.append("<div class=\"muted\">").append(e(i.addressLine())).append("</div>");
        List<String> contact = new ArrayList<>();
        if (i != null && notBlank(i.email())) contact.add(i.email());
        if (i != null && notBlank(i.phone())) contact.add(i.phone());
        if (!contact.isEmpty()) h.append("<div class=\"muted\">").append(e(String.join("  ·  ", contact))).append("</div>");
        if (!facts.isEmpty()) h.append("<div class=\"muted\">").append(e(String.join("  ·  ", facts))).append("</div>");

        Look look = look(p.status());
        h.append("</td><td class=\"lh-r\">")
         .append("<div class=\"kicker\">").append(e(typeLabel(p.contractType()))).append("</div>")
         .append("<div class=\"docno\">").append(e(p.number())).append("</div>");
        if (p.revisionNo() > 1) h.append("<div class=\"muted small\">Revision ").append(p.revisionNo()).append("</div>");
        h.append("<div class=\"pill\" style=\"background:").append(look.bg()).append(";color:").append(look.fg()).append("\">")
         .append(e(look.label())).append("</div></td></tr></table>");
    }

    private static void titleBlock(StringBuilder h, ContractPrint p) {
        h.append("<h1 class=\"title\">").append(e(p.title())).append("</h1>");
        String between = between(p.signers());
        if (!between.isEmpty()) h.append("<div class=\"between\">").append(e(between)).append("</div>");
    }

    private static void banner(StringBuilder h, ContractPrint p) {
        String s = p.status() == null ? "" : p.status();
        switch (s) {
            case "DRAFT", "UNDER_REVIEW" -> note(h, "warn", "Draft for review",
                    "This copy is not the agreed text and must not be signed. The final version is sent to each party for electronic signature.");
            case "SENT" -> note(h, "info", "Awaiting signatures",
                    "Not every party has signed yet, so this agreement has not been concluded.");
            case "WITHDRAWN" -> note(h, "danger", "Signing withdrawn",
                    "The sender withdrew this signing request. It was not concluded; signatures already given are kept on record only.");
            case "TERMINATED" -> note(h, "danger", "Terminated" + (p.terminatedAt() != null ? " on " + DATE.format(p.terminatedAt().atZone(SAST)) : ""),
                    notBlank(p.terminationReason()) ? "Reason given: " + p.terminationReason() : "This agreement was signed and later terminated.");
            case "EXPIRED" -> note(h, "muted", "Expired" + (p.endDate() != null ? " on " + DATE.format(p.endDate()) : ""),
                    "The term of this agreement has ended.");
            default -> { }
        }
    }

    private static void note(StringBuilder h, String tone, String head, String text) {
        h.append("<table class=\"note note-").append(tone).append("\"><tr><td><span class=\"note-h\">").append(e(head))
         .append("</span>  ").append(e(text)).append("</td></tr></table>");
    }

    private static void summary(StringBuilder h, ContractPrint p) {
        List<String[]> cells = new ArrayList<>();
        cells.add(new String[]{"Contract value", money(p.value(), p.currency())});
        cells.add(new String[]{"Commencement", p.startDate() == null ? DASH : DATE.format(p.startDate())});
        cells.add(new String[]{"Expiry", p.endDate() == null ? "No fixed end date" : DATE.format(p.endDate())});
        cells.add(new String[]{"Term", term(p.startDate(), p.endDate())});
        cells.add(new String[]{"Renewal", p.autoRenew() ? "Automatic, " + p.renewalNoticeDays() + " days' notice" : "Does not renew automatically"});
        cells.add(new String[]{"Signature type", methodLabel(p.requiredSigningMethod())});
        cells.add(new String[]{"Concluded", p.signedAt() == null ? "Not yet" : DATE_SHORT.format(p.signedAt()) + " SAST"});
        cells.add(new String[]{"Reference", p.number()});

        h.append("<table class=\"summary\">");
        for (int r = 0; r < cells.size(); r += 4) {
            h.append("<tr>");
            for (int c = r; c < r + 4; c++) {
                String[] kv = c < cells.size() ? cells.get(c) : new String[]{"", ""};
                h.append("<td><div class=\"lbl\">").append(e(kv[0])).append("</div><div class=\"val\">").append(e(kv[1])).append("</div></td>");
            }
            h.append("</tr>");
        }
        h.append("</table>");
    }

    private static void parties(StringBuilder h, ContractPrint p) {
        if (p.signers().isEmpty()) return;
        h.append("<h2 class=\"sec\">The parties</h2><table class=\"cards\">");
        List<ContractPrint.Signer> s = p.signers();
        for (int i = 0; i < s.size(); i += 2) {
            h.append("<tr>");
            for (int j = i; j < i + 2; j++) {
                if (j >= s.size()) { h.append("<td class=\"card-gap\"></td>"); continue; }
                ContractPrint.Signer x = s.get(j);
                h.append("<td class=\"card\"><div class=\"lbl\">").append(e(nice(x.role()).isEmpty() ? "Party" : nice(x.role()))).append("</div>");
                String org = partyOrganisation(x, p);
                if (notBlank(org)) {
                    h.append("<div class=\"pname\">").append(e(org)).append("</div>")
                     .append("<div>Represented by ").append(e(x.fullName())).append("</div>");
                } else {
                    h.append("<div class=\"pname\">").append(e(x.fullName())).append("</div>");
                }
                if (notBlank(x.idNumber())) h.append("<div class=\"muted\">").append(e(identityLine(x.idNumber()))).append("</div>");
                if (notBlank(x.email())) h.append("<div class=\"muted\">").append(e(x.email())).append("</div>");
                h.append("</td>");
            }
            h.append("</tr>");
        }
        h.append("</table>");
    }

    private static void terms(StringBuilder h, ContractPrint p) {
        h.append("<div class=\"rule\"></div><div class=\"terms\">");
        if (notBlank(p.bodyHtml())) h.append(p.bodyHtml());
        else h.append("<p class=\"muted\">No terms have been entered.</p>");
        h.append("</div>");
    }

    // ── execution page ───────────────────────────────────────────────────────

    private static void execution(StringBuilder h, ContractPrint p) {
        h.append("<div class=\"page\"></div><h2 class=\"sec\">Execution</h2>");
        boolean concluded = p.signedAt() != null;
        h.append("<p class=\"lead\">")
         .append(e(concluded
                 ? "The parties signed this agreement electronically on the dates and times below. How each signature was made is recorded in the certificate of completion."
                 : "Each party signs below. Signatures given electronically are recorded in the certificate of completion."))
         .append("</p>");

        for (ContractPrint.Signer x : p.signers()) {
            h.append("<table class=\"sig\"><tr><td class=\"sig-l\"><div class=\"sig-box\">");
            if (x.signed() && x.signatureImage() != null) {
                h.append("<img class=\"sig-img\" src=\"").append(x.signatureImage()).append("\" alt=\"\"/>");
            } else if (x.signed()) {
                h.append("<div class=\"sig-typed\">").append(e(x.fullName())).append("</div>");
            } else {
                h.append("<div class=\"sig-empty\">&#160;</div>");
            }
            h.append("</div><div class=\"sig-name\">").append(e(x.fullName())).append("</div><div class=\"muted\">")
             .append(e(joinNonBlank("  ·  ", nice(x.role()), partyOrganisation(x, p)))).append("</div></td>");

            h.append("<td class=\"sig-r\">");
            if (x.signed()) {
                h.append("<div class=\"st st-ok\">Signed</div>")
                 .append("<div>").append(e(DATE_SHORT.format(x.signedAt()))).append(" SAST</div>")
                 .append("<div class=\"muted\">").append(e(channelLine(x))).append("</div>");
                if (x.witnessed()) h.append("<div class=\"muted\">Recorded in person by a staff member</div>");
            } else if (x.declined()) {
                h.append("<div class=\"st st-bad\">Declined</div>");
                if (x.declinedAt() != null) h.append("<div>").append(e(DATE_SHORT.format(x.declinedAt()))).append(" SAST</div>");
            } else {
                h.append("<div class=\"st st-wait\">Awaiting signature</div>")
                 .append("<div class=\"muted\">Date: ____________________</div>");
            }
            h.append("<div class=\"muted small\">Signing order ").append(x.signingOrder()).append("</div></td></tr></table>");
        }
    }

    // ── certificate of completion ────────────────────────────────────────────

    private static void certificate(StringBuilder h, ContractPrint p) {
        h.append("<div class=\"page\"></div><table class=\"cert-head\"><tr><td>")
         .append("<div class=\"kicker\">Signing record</div><h2 class=\"cert-title\">Certificate of completion</h2>")
         .append("<div class=\"muted\">").append(e(p.number() + "  ·  " + p.title())).append("</div></td>");
        if (p.qrDataUri() != null) h.append("<td class=\"qr-cell\"><img class=\"qr\" src=\"").append(p.qrDataUri()).append("\" alt=\"\"/></td>");
        h.append("</tr></table>");

        h.append("<table class=\"kv\">");
        kv(h, "Document", p.title() + " (" + typeLabel(p.contractType()) + ")");
        kv(h, "Reference", p.number() + (p.revisionNo() > 1 ? ", revision " + p.revisionNo() : ""));
        kv(h, "Record ID", p.contractId());
        kv(h, "Issued by", issuerName(p));
        kv(h, "Status", look(p.status()).label());
        kv(h, "Sent for signature", p.sentAt() == null ? DASH : DATE_TIME.format(p.sentAt()));
        kv(h, "Concluded", p.signedAt() == null ? "Not yet: " + signedCount(p) + " of " + p.signers().size() + " signed" : DATE_TIME.format(p.signedAt()));
        kv(h, "Signature type", methodLabel(p.requiredSigningMethod()));
        kv(h, "Time zone", "South African Standard Time (UTC+02:00)");
        h.append("</table>");

        if (notBlank(p.bodyHash())) {
            h.append("<table class=\"fp\"><tr><td><div class=\"lbl\">Fingerprint of the agreed text (SHA-256)</div>")
             .append("<div class=\"mono\">").append(e(groups(p.bodyHash()))).append("</div>");
            if (p.bodyLockedAt() != null)
                h.append("<div class=\"muted small\">Text locked when sent for signature, ").append(e(DATE_TIME.format(p.bodyLockedAt()))).append(" SAST. Any change to the text gives a different fingerprint.</div>");
            h.append("</td></tr></table>");
        }

        h.append("<h3 class=\"sub\">Signer events</h3>");
        for (ContractPrint.Signer x : p.signers()) signerEvents(h, x, p);

        if (p.verifyUrl() != null && notBlank(p.verifyCode())) {
            h.append("<table class=\"verify\"><tr><td><div class=\"lbl\">Check this document</div>")
             .append("<div>Scan the QR code, or open <b>").append(e(displayUrl(p.verifyUrl()))).append("</b> and enter code <span class=\"code\">")
             .append(e(p.verifyCode())).append("</span>, to see its current status and confirm the fingerprint above.</div></td></tr></table>");
        }

        h.append("<div class=\"about\"><div class=\"lbl\">About this record</div>")
         .append("<p>").append(e("Each signer opened a personal link sent by " + issuerName(p) + ", confirmed a one-time code sent to the contact details "
                 + "shown above, reviewed the agreement and chose to sign it. This certificate records those steps, the time of each and the "
                 + "network address and device used.")).append("</p>")
         .append("<p>").append(e(methodParagraph(p.requiredSigningMethod()))).append("</p>")
         .append("<p>").append(e("Some agreements cannot be concluded electronically, for example agreements for the sale of immovable property, "
                 + "leases of immovable property for longer than 20 years, wills and bills of exchange (ECTA section 4 and Schedule 2). Where a law "
                 + "requires a signature, an advanced electronic signature must be used (ECTA section 13(1)).")).append("</p>")
         .append("<p>").append(e("Personal information on this page is processed to record and prove how this agreement was signed, in line with "
                 + "the Protection of Personal Information Act 4 of 2013. Phone and identity numbers are partly hidden.")).append("</p>")
         .append("<p class=\"muted\">").append(e("Generated " + DATE_TIME.format(p.generatedAt()) + " SAST for " + issuerName(p)
                 + (p.poweredBy() ? " by HandyFlow." : "."))).append("</p></div>");
    }

    private static void signerEvents(StringBuilder h, ContractPrint.Signer x, ContractPrint p) {
        h.append("<table class=\"ev\"><tr class=\"ev-h\"><td colspan=\"3\"><b>").append(e(x.fullName())).append("</b>")
         .append("<span class=\"ev-sub\">  ").append(e(joinNonBlank("  ·  ", nice(x.role()), partyOrganisation(x, p), x.email()))).append("</span></td></tr>");
        event(h, "Invitation sent", x.emailSentAt(), notBlank(x.email()) ? "By email to " + x.email() : "Link issued");
        event(h, "Agreement opened", x.viewedAt(), null);
        event(h, "Code sent", x.otpSentAt(), notBlank(x.phoneLast4()) || notBlank(x.phone())
                ? "By SMS to phone ending " + (notBlank(x.phoneLast4()) ? x.phoneLast4() : tail(x.phone())) : null);
        event(h, "Code confirmed", x.otpVerifiedAt(), null);
        if (x.declined()) event(h, "Declined", x.declinedAt(), notBlank(x.declineReason()) ? "Reason: " + x.declineReason() : null);
        if (x.signed()) {
            String where = joinNonBlank("  ·  ",
                    notBlank(x.ipAddress()) ? "IP " + ip(x.ipAddress()) + ("TRUSTED_PROXY".equals(x.ipSource()) ? " (via proxy)" : "") : null,
                    device(x.userAgent()),
                    x.witnessed() ? "Recorded in person by staff" : null);
            event(h, "Signed", x.signedAt(), where);
        } else if (!x.declined()) {
            h.append("<tr><td class=\"ev-k\">Signed</td><td class=\"ev-t muted\">Not yet</td><td></td></tr>");
        }
        h.append("</table>");
    }

    private static void event(StringBuilder h, String what, Instant when, String detail) {
        if (when == null) return;
        h.append("<tr><td class=\"ev-k\">").append(e(what)).append("</td><td class=\"ev-t\">").append(e(DATE_TIME.format(when)))
         .append("</td><td class=\"ev-d\">").append(detail == null ? "" : e(detail)).append("</td></tr>");
    }

    private static void kv(StringBuilder h, String k, String v) {
        h.append("<tr><td class=\"k\">").append(e(k)).append("</td><td class=\"v\">").append(e(v)).append("</td></tr>");
    }

    // ── styles ───────────────────────────────────────────────────────────────

    private static String css(ContractPrint p) {
        String a = hex(p.accent(), "#1B3A6B");
        String soft = hex(p.accentSoft(), "#E8EDF4");
        return """
            @page { size: A4; margin: 20mm 18mm 20mm 18mm;
              @top-left { content: element(hdr); }
              @bottom-left { content: element(ftr); }
              @bottom-right { content: "Page " counter(page) " of " counter(pages);
                font-family: 'Liberation Sans', sans-serif; font-size: 7pt; color: #6B7280; } }
            @page :first { margin-top: 14mm; @top-left { content: none; } }
            * { box-sizing: border-box; }
            body { font-family: 'Liberation Sans', sans-serif; font-size: 9pt; color: #1F2937; margin: 0; line-height: 1.45; }
            table { border-collapse: collapse; width: 100%; }
            td { vertical-align: top; padding: 0; }
            p { margin: 0 0 6pt; }
            b, strong { font-weight: 700; }
            .muted { color: #6B7280; }
            .small { font-size: 7.5pt; }
            .right { text-align: right; }
            .mono { font-family: 'Liberation Mono', monospace; font-size: 8pt; }
            .lbl { font-size: 6.8pt; letter-spacing: .09em; text-transform: uppercase; color: #6B7280; font-weight: 700; margin-bottom: 2pt; }
            #hdr { position: running(hdr); font-size: 7pt; color: #6B7280; }
            #hdr .hdr-no { color: #111827; font-weight: 700; }
            #ftr { position: running(ftr); font-size: 7pt; color: #6B7280; }
            #ftr .pw { color: #9CA3AF; }
            .watermark { position: fixed; top: 108mm; left: 0; width: 174mm; text-align: center; font-size: 88pt; font-weight: 700;
              color: #E5E7EB; letter-spacing: .08em; transform: rotate(-32deg); z-index: -1; }
            .bar { height: 5pt; background: ACCENT; margin-bottom: 12pt; }
            .lh-l { width: 62%; }
            .lh-r { text-align: right; }
            .logo { max-height: 44pt; max-width: 180pt; }
            .co { font-size: 10pt; font-weight: 700; margin: 5pt 0 1pt; color: #111827; }
            .co-big { font-size: 19pt; font-weight: 700; color: ACCENT; margin-bottom: 3pt; }
            .kicker { font-size: 7.5pt; letter-spacing: .14em; text-transform: uppercase; color: ACCENT; font-weight: 700; }
            .docno { font-size: 12pt; font-weight: 700; color: #111827; margin-top: 2pt; }
            .pill { display: inline-block; margin-top: 6pt; padding: 3pt 9pt; border-radius: 9pt; font-size: 7pt; font-weight: 700; letter-spacing: .08em; }
            .title { font-size: 22pt; line-height: 1.15; font-weight: 700; color: #111827; margin: 22pt 0 4pt; }
            .between { font-size: 10pt; color: #4B5563; margin-bottom: 12pt; }
            .note { margin: 0 0 12pt; page-break-inside: avoid; }
            .note td { padding: 7pt 10pt; font-size: 8.5pt; border-left: 3pt solid #9CA3AF; background: #F3F4F6; }
            .note-h { font-weight: 700; }
            .note-warn td { border-left-color: #D97706; background: #FFFBEB; }
            .note-info td { border-left-color: #0284C7; background: #F0F9FF; }
            .note-danger td { border-left-color: #DC2626; background: #FEF2F2; }
            .summary { border-top: 2pt solid ACCENT; background: SOFT; margin-bottom: 16pt; page-break-inside: avoid; }
            .summary td { width: 25%; padding: 8pt 10pt; border-bottom: 0.5pt solid #FFFFFF; }
            .summary .val { font-size: 9.5pt; font-weight: 700; color: #111827; }
            h2.sec { font-size: 8pt; letter-spacing: .14em; text-transform: uppercase; color: ACCENT; margin: 0 0 6pt; font-weight: 700; }
            .cards { margin-bottom: 14pt; border-collapse: separate; border-spacing: 0 6pt; }
            .card { width: 49%; padding: 8pt 10pt; border-left: 2.5pt solid ACCENT; background: #F9FAFB; }
            .card-gap { width: 49%; }
            .pname { font-size: 10.5pt; font-weight: 700; color: #111827; }
            .rule { border-top: 0.75pt solid #D1D5DB; margin: 4pt 0 14pt; }
            .terms { font-family: 'Liberation Serif', serif; font-size: 10.5pt; line-height: 1.55; color: #111827; }
            .terms h1, .terms h2, .terms h3, .terms h4, .terms h5, .terms h6 { font-family: 'Liberation Sans', sans-serif; color: #111827;
              page-break-after: avoid; margin: 14pt 0 5pt; line-height: 1.25; }
            .terms h1 { font-size: 13pt; } .terms h2 { font-size: 12pt; color: ACCENT; } .terms h3 { font-size: 10.5pt; } .terms h4, .terms h5, .terms h6 { font-size: 10pt; }
            .terms p { margin: 0 0 7pt; orphans: 3; widows: 3; text-align: justify; }
            .terms ul, .terms ol { margin: 0 0 7pt 0; padding-left: 16pt; }
            .terms li { margin-bottom: 3pt; }
            .terms table { margin: 6pt 0 10pt; font-size: 9.5pt; }
            .terms th, .terms td { border: 0.5pt solid #D1D5DB; padding: 4pt 6pt; text-align: left; }
            .terms th { background: #F3F4F6; font-family: 'Liberation Sans', sans-serif; font-size: 8.5pt; }
            .terms blockquote { margin: 6pt 0 10pt; padding: 4pt 10pt; border-left: 2.5pt solid SOFTEDGE; color: #374151; }
            .terms hr { border: none; border-top: 0.5pt solid #D1D5DB; margin: 10pt 0; }
            .page { page-break-before: always; height: 0; }
            .lead { color: #4B5563; margin-bottom: 14pt; }
            .sig { margin-bottom: 18pt; page-break-inside: avoid; }
            .sig-l { width: 58%; padding-right: 18pt; }
            .sig-r { padding-top: 22pt; font-size: 8.5pt; }
            .sig-box { height: 58pt; border-bottom: 1pt solid #111827; position: relative; }
            .sig-img { max-height: 52pt; max-width: 220pt; margin-top: 4pt; }
            .sig-typed { font-family: 'Liberation Serif', serif; font-style: italic; font-size: 22pt; color: #1E3A8A; padding-top: 22pt; }
            .sig-empty { height: 56pt; }
            .sig-name { font-weight: 700; color: #111827; margin-top: 4pt; font-size: 9.5pt; }
            .st { font-size: 7pt; font-weight: 700; letter-spacing: .1em; text-transform: uppercase; margin-bottom: 3pt; }
            .st-ok { color: #166534; } .st-bad { color: #B91C1C; } .st-wait { color: #B45309; }
            .cert-head { margin-bottom: 10pt; }
            .cert-title { font-size: 18pt; font-weight: 700; color: #111827; margin: 2pt 0 2pt; }
            .qr-cell { width: 80pt; text-align: right; }
            .qr { width: 72pt; height: 72pt; }
            .kv { margin-bottom: 10pt; }
            .kv td { padding: 2.5pt 0; border-bottom: 0.5pt solid #F3F4F6; }
            .kv td.k { width: 30%; color: #6B7280; }
            .kv td.v { font-weight: 700; color: #111827; }
            .fp { margin-bottom: 12pt; page-break-inside: avoid; }
            .fp td { padding: 8pt 10pt; background: SOFT; border-left: 2.5pt solid ACCENT; }
            h3.sub { font-size: 8pt; letter-spacing: .14em; text-transform: uppercase; color: ACCENT; margin: 4pt 0 6pt; }
            .ev { margin-bottom: 9pt; page-break-inside: avoid; font-size: 8pt; }
            .ev td { padding: 3pt 6pt; border-bottom: 0.5pt solid #E5E7EB; }
            .ev-h td { background: #F3F4F6; padding: 5pt 6pt; font-size: 8.5pt; border-bottom: none; }
            .ev-sub { color: #6B7280; font-size: 7.5pt; }
            .ev-k { width: 22%; color: #374151; font-weight: 700; }
            .ev-t { width: 26%; white-space: nowrap; }
            .ev-d { color: #4B5563; }
            .verify { margin: 4pt 0 10pt; page-break-inside: avoid; }
            .verify td { padding: 7pt 10pt; border: 0.75pt solid #E5E7EB; }
            .code { font-family: 'Liberation Mono', monospace; font-weight: 700; font-size: 9pt; color: #111827; letter-spacing: .04em; }
            .about { font-size: 7.5pt; color: #4B5563; }
            .about p { margin: 0 0 4pt; }
            """.replace("SOFTEDGE", a).replace("ACCENT", a).replace("SOFT", soft);
    }

    // ── wording ──────────────────────────────────────────────────────────────

    static String methodParagraph(String method) {
        String m = method == null ? "SIMPLE_ELECTRONIC" : method;
        return switch (m) {
            case "ADVANCED_ELECTRONIC" -> "This agreement was marked as needing an advanced electronic signature. The signatures recorded here are not "
                    + "advanced electronic signatures; the advanced signature must be completed separately with an accredited provider.";
            case "WET_INK", "IN_PERSON" -> "This agreement was marked as needing a handwritten signature. The electronic record here does not replace it.";
            default -> "The signatures are electronic signatures as described in the Electronic Communications and Transactions Act 25 of 2002 "
                    + "(ECTA), not advanced electronic signatures. This record of how each signer was identified and how the text was kept unchanged "
                    + "is kept as evidence of the signing (ECTA section 15).";
        };
    }

    static String methodLabel(String m) {
        if (m == null || m.isBlank() || "SIMPLE_ELECTRONIC".equals(m)) return "Electronic signature with one-time code";
        return switch (m) {
            case "ADVANCED_ELECTRONIC" -> "Advanced electronic signature required";
            case "WET_INK" -> "Handwritten signature required";
            case "IN_PERSON" -> "Signed in person";
            default -> nice(m);
        };
    }

    private record Look(String label, String fg, String bg) {}

    private static Look look(String status) {
        String s = status == null ? "DRAFT" : status;
        return switch (s) {
            case "SIGNED" -> new Look("SIGNED", "#166534", "#DCFCE7");
            case "SENT" -> new Look("AWAITING SIGNATURES", "#92400E", "#FEF3C7");
            case "UNDER_REVIEW" -> new Look("UNDER REVIEW", "#92400E", "#FEF3C7");
            case "TERMINATED" -> new Look("TERMINATED", "#991B1B", "#FEE2E2");
            case "WITHDRAWN" -> new Look("WITHDRAWN", "#991B1B", "#FEE2E2");
            case "EXPIRED" -> new Look("EXPIRED", "#374151", "#E5E7EB");
            case "ARCHIVED" -> new Look("ARCHIVED", "#374151", "#E5E7EB");
            default -> new Look("DRAFT", "#374151", "#E5E7EB");
        };
    }

    static String watermark(String status) {
        if (status == null) return "DRAFT";
        return switch (status) {
            case "DRAFT", "UNDER_REVIEW" -> "DRAFT";
            case "SENT" -> "NOT SIGNED";
            case "WITHDRAWN" -> "WITHDRAWN";
            default -> null;
        };
    }

    // ── small formatting helpers (package-private for tests) ────────────────

    static String e(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder(s.length() + 16);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '&' -> b.append("&amp;");
                case '<' -> b.append("&lt;");
                case '>' -> b.append("&gt;");
                case '"' -> b.append("&quot;");
                case '\'' -> b.append("&#39;");
                default -> { if (c >= 0x20 || c == '\n' || c == '\t') b.append(c); }
            }
        }
        return b.toString();
    }

    static String money(BigDecimal v, String currency) {
        if (v == null) return "Not stated";
        String cur = currency == null || currency.isBlank() || "ZAR".equalsIgnoreCase(currency) ? "R" : currency.toUpperCase(Locale.ROOT);
        return cur + " " + String.format(Locale.US, "%,.2f", v);
    }

    static String term(LocalDate start, LocalDate end) {
        if (start == null || end == null || end.isBefore(start)) return DASH;
        Period p = Period.between(start, end.plusDays(1));
        List<String> parts = new ArrayList<>();
        if (p.getYears() > 0) parts.add(p.getYears() + (p.getYears() == 1 ? " year" : " years"));
        if (p.getMonths() > 0) parts.add(p.getMonths() + (p.getMonths() == 1 ? " month" : " months"));
        if (p.getDays() > 0 || parts.isEmpty()) parts.add(p.getDays() + (p.getDays() == 1 ? " day" : " days"));
        return String.join(", ", parts);
    }

    static String typeLabel(String type) {
        String n = nice(type);
        if (n.isEmpty()) return "Agreement";
        if ("Nda".equals(n)) return "Non-disclosure agreement";
        return n.toLowerCase(Locale.ROOT).contains("agreement") || n.toLowerCase(Locale.ROOT).contains("contract") ? n : n + " agreement";
    }

    static String nice(String s) {
        if (s == null || s.isBlank()) return "";
        String t = s.trim().replace('_', ' ').toLowerCase(Locale.ROOT);
        return Character.toUpperCase(t.charAt(0)) + t.substring(1);
    }

    /** Everything but the last four characters hidden: "8001015009087" -> "•••••••••9087". */
    static String maskTail(String s) {
        if (s == null) return "";
        String t = s.replaceAll("\\s+", "");
        if (t.length() <= 4) return DOT.repeat(t.length());
        return DOT.repeat(Math.min(9, t.length() - 4)) + t.substring(t.length() - 4);
    }

    private static final java.util.regex.Pattern COMPANY_REG = java.util.regex.Pattern.compile("^\\d{4}/\\d{6}/\\d{2}$");
    private static final java.util.regex.Pattern SA_ID = java.util.regex.Pattern.compile("^\\d{13}$");

    /**
     * A company registration number (CIPC, yyyy/nnnnnn/nn) is public and printed in full; an identity or passport number is
     * personal information under POPIA and shows only its last four characters.
     */
    static String identityLine(String raw) {
        String t = raw == null ? "" : raw.trim();
        if (COMPANY_REG.matcher(t).matches()) return "Reg. no. " + t;
        if (SA_ID.matcher(t.replaceAll("\\s+", "")).matches()) return "ID no. " + maskTail(t);
        return "ID / passport no. " + maskTail(t);
    }

    /** "https://app.handyflow.co.za/verify-contract?x" -> "app.handyflow.co.za/verify-contract". */
    static String displayUrl(String url) {
        String u = url.replaceFirst("^https?://", "");
        int q = u.indexOf('?');
        return q >= 0 ? u.substring(0, q) : u;
    }

    private static String tail(String phone) {
        String d = phone == null ? "" : phone.replaceAll("[^0-9]", "");
        return d.length() <= 4 ? d : d.substring(d.length() - 4);
    }

    static String channelLine(ContractPrint.Signer x) {
        String last4 = notBlank(x.phoneLast4()) ? x.phoneLast4() : notBlank(x.phone()) ? tail(x.phone()) : null;
        return "Electronic signature, one-time code" + (last4 != null && !last4.isEmpty() ? " to phone ending " + last4 : "");
    }

    /** "Chrome 131 on Windows" from a user agent; falls back to the first 60 characters. */
    static String device(String ua) {
        if (ua == null || ua.isBlank()) return null;
        String browser = ua.contains("Edg/") ? "Edge" : ua.contains("SamsungBrowser") ? "Samsung Internet" : ua.contains("OPR/") ? "Opera"
                : ua.contains("Firefox/") ? "Firefox" : ua.contains("Chrome/") ? "Chrome" : ua.contains("Safari/") ? "Safari" : null;
        String os = ua.contains("iPhone") ? "iPhone" : ua.contains("iPad") ? "iPad" : ua.contains("Android") ? "Android"
                : ua.contains("Windows") ? "Windows" : ua.contains("Mac OS X") || ua.contains("Macintosh") ? "macOS"
                : ua.contains("Linux") ? "Linux" : null;
        if (browser == null && os == null) return ua.length() > 60 ? ua.substring(0, 60) + "…" : ua;
        String version = null;
        if (browser != null) {
            String key = switch (browser) { case "Edge" -> "Edg/"; case "Opera" -> "OPR/"; case "Samsung Internet" -> "SamsungBrowser/";
                case "Firefox" -> "Firefox/"; case "Chrome" -> "Chrome/"; default -> "Version/"; };
            int i = ua.indexOf(key);
            if (i >= 0) {
                int s = i + key.length(), end = s;
                while (end < ua.length() && Character.isDigit(ua.charAt(end))) end++;
                if (end > s) version = ua.substring(s, end);
            }
        }
        return (browser == null ? "Browser" : browser + (version == null ? "" : " " + version)) + (os == null ? "" : " on " + os);
    }

    static String ip(String ip) {
        if (ip == null) return "";
        return "0:0:0:0:0:0:0:1".equals(ip) || "::1".equals(ip) ? "127.0.0.1 (this server)" : ip;
    }

    /** SHA-256 hex in groups of eight, so a person can compare it by eye. */
    static String groups(String hash) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < hash.length(); i += 8) {
            if (i > 0) b.append(' ');
            b.append(hash, i, Math.min(hash.length(), i + 8));
        }
        return b.toString();
    }

    private static String between(List<ContractPrint.Signer> signers) {
        if (signers.isEmpty()) return "";
        List<String> names = new ArrayList<>();
        for (ContractPrint.Signer s : signers) {
            String n = notBlank(s.companyName()) ? s.companyName() : s.fullName();
            if (n != null && !names.contains(n)) names.add(n);
        }
        if (names.size() == 1) return "Between " + names.get(0);
        return "Between " + String.join(", ", names.subList(0, names.size() - 1)) + " and " + names.get(names.size() - 1);
    }

    private static String partyOrganisation(ContractPrint.Signer x, ContractPrint p) {
        if (notBlank(x.companyName())) return x.companyName();
        return null;
    }

    private static int signedCount(ContractPrint p) {
        int n = 0;
        for (ContractPrint.Signer s : p.signers()) if (s.signed()) n++;
        return n;
    }

    private static String issuerName(ContractPrint p) {
        return p.issuer() == null || !notBlank(p.issuer().name()) ? "Company" : p.issuer().name();
    }

    private static String hex(String v, String fallback) {
        return v != null && v.matches("^#[0-9A-Fa-f]{6}$") ? v : fallback;
    }

    private static String joinNonBlank(String sep, String... parts) {
        List<String> out = new ArrayList<>();
        for (String s : parts) if (notBlank(s)) out.add(s);
        return String.join(sep, out);
    }

    private static boolean notBlank(String s) { return s != null && !s.isBlank(); }
}
