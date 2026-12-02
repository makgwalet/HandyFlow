package za.co.handyflow.platform.recruitmentagency.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.recruitmentagency.domain.model.*;
import za.co.handyflow.platform.recruitmentagency.domain.repository.*;
import za.co.handyflow.platform.recruitmentagency.dto.ReportDtos.*;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.*;
import java.util.stream.Collectors;

import static za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyReportMath.*;

/**
 * What the agency needs to see without digging: the dashboard, the daily pipeline, every role, every invoice, and the reports. Reads only,
 * all scoped to the signed-in agency. Agencies hold hundreds, not millions, of rows, so each call loads the agency's records and works
 * them out in memory with the rules in {@link RecAgencyReportMath}.
 */
@Service
@RequiredArgsConstructor
public class RecruitmentAgencyReportService {

    private static final ZoneId ZONE = ZoneId.of("Africa/Johannesburg");
    private static final Set<String> OPEN_APPLICATION = Set.of("APPLIED", "SCREENING", "SHORTLISTED");
    private static final Set<String> AT_CLIENT = Set.of("SUBMITTED", "CLIENT_REVIEW", "CLIENT_INTERVIEW", "OFFERED");
    private static final Set<String> WON = Set.of("PLACED", "COMPLETED");

    private final RecAgencyClientRepository clientRepo;
    private final RecAgencyCandidateRepository candidateRepo;
    private final RecAgencyRequisitionRepository requisitionRepo;
    private final RecAgencyApplicationRepository applicationRepo;
    private final RecAgencyPlacementRepository placementRepo;
    private final RecAgencyInvoiceRepository invoiceRepo;
    private final RecAgencyCandidateConsentRepository consentRepo;
    private final RecAgencyClientAgreementRepository agreementRepo;
    private final RecAgencyErasureRequestRepository erasureRepo;

    /** Everything the calculations need, loaded once per request. */
    private final class Data {
        final UUID tenant;
        final LocalDate today = LocalDate.now(ZONE);
        final Map<UUID, RecAgencyClient> clients;
        final Map<UUID, RecAgencyCandidate> candidates;
        final Map<UUID, RecAgencyRequisition> requisitions;
        final List<RecAgencyApplication> applications;
        final List<RecAgencyPlacement> placements;
        final List<RecAgencyInvoice> invoices;
        Data(UUID tenant) {
            this.tenant = tenant;
            clients = clientRepo.findAllForTenant(tenant).stream().collect(Collectors.toMap(RecAgencyClient::getId, c -> c));
            candidates = candidateRepo.findAllForTenant(tenant).stream().collect(Collectors.toMap(RecAgencyCandidate::getId, c -> c));
            requisitions = requisitionRepo.findAllForTenant(tenant).stream().collect(Collectors.toMap(RecAgencyRequisition::getId, r -> r));
            applications = applicationRepo.findAllForTenant(tenant);
            placements = placementRepo.findAllForTenant(tenant);
            invoices = invoiceRepo.findAllForTenant(tenant);
        }
        String clientName(UUID id) { RecAgencyClient c = clients.get(id); return c == null ? "Unknown client" : c.getTradingName(); }
        String candidateName(UUID id) { RecAgencyCandidate c = candidates.get(id); return c == null ? "Unknown candidate" : c.getFullName(); }
        String roleTitle(UUID id) { RecAgencyRequisition r = requisitions.get(id); return r == null ? "Unknown role" : r.getTitle(); }
        UUID roleClient(UUID reqId) { RecAgencyRequisition r = requisitions.get(reqId); return r == null ? null : r.getClientId(); }
        LocalDate day(Instant i) { return i == null ? null : LocalDate.ofInstant(i, ZONE); }
    }

    // ── Dashboard ────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Dashboard dashboard(TenantId tenantId) {
        Data d = new Data(tenantId.getValue());
        LocalDate today = d.today;

        List<RecAgencyRequisition> open = d.requisitions.values().stream().filter(r -> "OPEN".equals(r.getStatus())).toList();
        List<RecAgencyRequisition> quiet = open.stream().filter(r -> isQuiet(d, r)).toList();
        long toScreen = d.applications.stream().filter(a -> "APPLIED".equals(a.getStage())).count();
        long active = d.applications.stream().filter(a -> OPEN_APPLICATION.contains(a.getStage())).count();
        long atClient = d.placements.stream().filter(p -> AT_CLIENT.contains(p.getStage())).count();
        List<RecAgencyPlacement> inGuarantee = d.placements.stream()
                .filter(p -> "PLACED".equals(p.getStage()) && p.getGuaranteeEndsAt() != null && !p.getGuaranteeEndsAt().isBefore(today)).toList();
        List<RecAgencyPlacement> ending = inGuarantee.stream().filter(p -> within(p.getGuaranteeEndsAt(), today, SOON_DAYS)).toList();

        YearMonth thisMonth = YearMonth.from(today);
        List<RecAgencyPlacement> wonThisMonth = d.placements.stream()
                .filter(p -> WON.contains(p.getStage()) && p.getPlacedAt() != null && YearMonth.from(d.day(p.getPlacedAt())).equals(thisMonth)).toList();
        BigDecimal fees = wonThisMonth.stream().map(p -> nz(p.getPlacementFeeAmount())).reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal outstanding = BigDecimal.ZERO, overdueSum = BigDecimal.ZERO;
        List<RecAgencyInvoice> overdue = new ArrayList<>(), needCredit = new ArrayList<>();
        for (RecAgencyInvoice i : d.invoices) {
            if (!"DRAFT".equals(i.getStatus())) outstanding = outstanding.add(i.balance());
            if (isOverdue(i.getStatus(), i.balance(), i.getDueDate(), today)) { overdueSum = overdueSum.add(i.balance()); overdue.add(i); }
            if (i.isCreditNoteRequired()) needCredit.add(i);
        }

        List<RecAgencyCandidateConsent> consents = consentRepo.findAllForTenant(d.tenant);
        Set<UUID> expiringCandidates = consents.stream()
                .filter(c -> c.isValidOn(today) && within(c.getExpiresOn(), today, EXPIRY_WARNING_DAYS)).map(RecAgencyCandidateConsent::getCandidateId)
                .filter(id -> !hasLaterValidConsent(consents, id, today)).collect(Collectors.toSet());
        List<RecAgencyClientAgreement> expiringAgreements = agreementRepo.findAllForTenant(d.tenant).stream()
                .filter(a -> a.isInForce(today) && within(a.getValidTo(), today, EXPIRY_WARNING_DAYS)).toList();

        long erasurePending = erasureRepo.findAllForTenant(d.tenant).stream().filter(r -> "PENDING".equals(r.getStatus())).count();
        Set<UUID> hasReplacement = d.requisitions.values().stream().map(RecAgencyRequisition::getReplacementForPlacementId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        List<RecAgencyPlacement> replacementsOwed = d.placements.stream()
                .filter(p -> "FAILED_GUARANTEE".equals(p.getStage()) && !hasReplacement.contains(p.getId())).toList();

        List<AttentionItem> attention = new ArrayList<>();
        for (RecAgencyInvoice i : overdue.stream().sorted(Comparator.comparing(RecAgencyInvoice::getDueDate)).limit(5).toList()) {
            attention.add(new AttentionItem("OVERDUE_INVOICE", "HIGH", "Invoice " + i.getInvoiceNumber() + " is overdue",
                    d.clientName(i.getClientId()) + " owes R " + i.balance().setScale(2) + ", " + daysBetween(i.getDueDate(), today) + " days late", "billing", i.getId()));
        }
        for (RecAgencyInvoice i : needCredit.stream().limit(5).toList()) {
            attention.add(new AttentionItem("CREDIT_NOTE_NEEDED", "HIGH", "Credit note needed on " + i.getInvoiceNumber(),
                    (i.getCreditNoteReason() == null ? "A placement failed its guarantee" : i.getCreditNoteReason()) + " (" + d.clientName(i.getClientId()) + ")", "billing", i.getId()));
        }
        for (RecAgencyPlacement p : ending.stream().sorted(Comparator.comparing(RecAgencyPlacement::getGuaranteeEndsAt)).limit(5).toList()) {
            long left = daysBetween(today, p.getGuaranteeEndsAt());
            attention.add(new AttentionItem("GUARANTEE_ENDING", left <= 7 ? "HIGH" : "MEDIUM",
                    d.candidateName(p.getCandidateId()) + "'s guarantee ends " + (left == 0 ? "today" : "in " + left + " days"),
                    d.roleTitle(p.getRequisitionId()) + " at " + d.clientName(p.getClientId()) + ". After this the fee can no longer be credited.", "reports", p.getId()));
        }
        for (RecAgencyPlacement p : replacementsOwed.stream().limit(5).toList()) {
            attention.add(new AttentionItem("REPLACEMENT_OWED", "HIGH", "Replacement owed for " + d.candidateName(p.getCandidateId()),
                    d.roleTitle(p.getRequisitionId()) + " at " + d.clientName(p.getClientId()) + " failed its guarantee. Open the replacement search from the role.",
                    "roles", p.getRequisitionId()));
        }
        if (erasurePending > 0) {
            attention.add(new AttentionItem("ERASURE_REQUESTS", "HIGH", erasurePending + (erasurePending == 1 ? " candidate has" : " candidates have") + " asked for their details to be erased",
                    "Candidates are entitled to an answer. Erase the details or explain why not.", "candidates", null));
        }
        if (toScreen > 0) {
            attention.add(new AttentionItem("TO_SCREEN", "MEDIUM", toScreen + (toScreen == 1 ? " application is" : " applications are") + " waiting to be screened",
                    "Score them and move them on, or reject them.", "pipeline", null));
        }
        if (!quiet.isEmpty()) {
            attention.add(new AttentionItem("QUIET_ROLES", "MEDIUM", quiet.size() + (quiet.size() == 1 ? " open role has" : " open roles have") + " had no activity for " + QUIET_ROLE_DAYS + " days",
                    quiet.stream().limit(3).map(RecAgencyRequisition::getTitle).collect(Collectors.joining(", ")), "roles", null));
        }
        for (RecAgencyClientAgreement a : expiringAgreements.stream().limit(3).toList()) {
            attention.add(new AttentionItem("AGREEMENT_EXPIRING", "MEDIUM", "Agreement with " + d.clientName(a.getClientId()) + " ends " + a.getValidTo(),
                    a.getTitle() + ". Renew it before the next submission.", "clients", a.getClientId()));
        }
        if (!expiringCandidates.isEmpty()) {
            attention.add(new AttentionItem("CONSENTS_EXPIRING", "LOW", expiringCandidates.size() + (expiringCandidates.size() == 1 ? " candidate's agreement ends" : " candidates' agreements end")
                    + " within " + EXPIRY_WARNING_DAYS + " days", "Ask them to renew, or you will have to stop using their details.", "candidates", null));
        }
        attention.sort(Comparator.comparingInt(a -> severityRank(a.severity())));

        return new Dashboard(open.size(), quiet.size(), (int) toScreen, (int) active, (int) atClient, inGuarantee.size(), ending.size(),
                wonThisMonth.size(), fees, outstanding, overdueSum, needCredit.size(), expiringCandidates.size(), expiringAgreements.size(), (int) erasurePending, replacementsOwed.size(), attention);
    }

    private static int severityRank(String s) { return "HIGH".equals(s) ? 0 : "MEDIUM".equals(s) ? 1 : 2; }
    private static BigDecimal nz(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }

    private boolean isQuiet(Data d, RecAgencyRequisition r) {
        LocalDate last = d.day(r.getCreatedAt());
        for (RecAgencyApplication a : d.applications) if (a.getRequisitionId().equals(r.getId())) last = later(last, d.day(a.getUpdatedAt()));
        for (RecAgencyPlacement p : d.placements) if (p.getRequisitionId().equals(r.getId())) last = later(last, d.day(p.getUpdatedAt()));
        return last != null && daysBetween(last, d.today) >= QUIET_ROLE_DAYS;
    }

    private static LocalDate later(LocalDate a, LocalDate b) { return a == null ? b : b == null ? a : a.isAfter(b) ? a : b; }

    private static boolean hasLaterValidConsent(List<RecAgencyCandidateConsent> all, UUID candidateId, LocalDate today) {
        // A candidate who has already renewed (another valid consent that outlasts the warning window) needs no warning.
        return all.stream().anyMatch(c -> c.getCandidateId().equals(candidateId) && c.isValidOn(today) && c.getExpiresOn().isAfter(today.plusDays(EXPIRY_WARNING_DAYS)));
    }

    // ── Pipeline ─────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<PipelineCard> pipeline(TenantId tenantId) {
        Data d = new Data(tenantId.getValue());
        List<RecAgencyCandidateConsent> consents = consentRepo.findAllForTenant(d.tenant);
        List<PipelineCard> cards = new ArrayList<>();
        for (RecAgencyApplication a : d.applications) {
            if (!OPEN_APPLICATION.contains(a.getStage())) continue;
            RecAgencyRequisition r = d.requisitions.get(a.getRequisitionId());
            if (r == null || !"OPEN".equals(r.getStatus())) continue;
            RecAgencyCandidate c = d.candidates.get(a.getCandidateId());
            String warning = hasValidConsent(consents, a.getCandidateId(), d.today) ? null : "No valid agreement to share their details";
            cards.add(new PipelineCard("APPLICATION", a.getId(), a.getStage(), a.getCandidateId(), d.candidateName(a.getCandidateId()), a.getRequisitionId(),
                    r.getTitle(), d.clientName(r.getClientId()), daysBetween(d.day(a.getUpdatedAt()), d.today), a.getScreeningScore(),
                    a.getSource() != null ? a.getSource() : (c == null ? null : c.getSource()), warning));
        }
        for (RecAgencyPlacement p : d.placements) {
            if (!AT_CLIENT.contains(p.getStage())) continue;
            cards.add(new PipelineCard("PLACEMENT", p.getId(), p.getStage(), p.getCandidateId(), d.candidateName(p.getCandidateId()), p.getRequisitionId(),
                    d.roleTitle(p.getRequisitionId()), d.clientName(p.getClientId()), daysBetween(d.day(p.getUpdatedAt()), d.today), null, null, null));
        }
        cards.sort(Comparator.comparingLong(PipelineCard::daysInStage).reversed());
        return cards;
    }

    private static boolean hasValidConsent(List<RecAgencyCandidateConsent> all, UUID candidateId, LocalDate today) {
        return all.stream().anyMatch(c -> c.getCandidateId().equals(candidateId) && c.isValidOn(today));
    }

    // ── Roles and invoices across every client ───────────────────────────────

    @Transactional(readOnly = true)
    public List<RoleRow> roles(TenantId tenantId, String status) {
        Data d = new Data(tenantId.getValue());
        String want = status == null || status.isBlank() || "ALL".equalsIgnoreCase(status) ? null : status.trim().toUpperCase(Locale.ROOT);
        return d.requisitions.values().stream()
                .filter(r -> want == null || want.equals(r.getStatus()))
                .map(r -> {
                    int apps = (int) d.applications.stream().filter(a -> a.getRequisitionId().equals(r.getId())).count();
                    int atClient = (int) d.placements.stream().filter(p -> p.getRequisitionId().equals(r.getId()) && AT_CLIENT.contains(p.getStage())).count();
                    int placed = (int) d.placements.stream().filter(p -> p.getRequisitionId().equals(r.getId()) && WON.contains(p.getStage())).count();
                    LocalDate end = "OPEN".equals(r.getStatus()) || r.getFilledAt() == null ? d.today : d.day(r.getFilledAt());
                    return new RoleRow(r.getId(), r.getRequisitionNumber(), r.getTitle(), r.getClientId(), d.clientName(r.getClientId()), r.getStatus(),
                            r.getLocation(), r.getEmploymentType(), apps, atClient, placed, daysBetween(d.day(r.getCreatedAt()), end),
                            r.isShowToCandidates(), r.getCreatedAt());
                })
                .sorted(Comparator.comparing(RoleRow::createdAt).reversed()).toList();
    }

    @Transactional(readOnly = true)
    public List<InvoiceRow> invoices(TenantId tenantId, String filter) {
        Data d = new Data(tenantId.getValue());
        String f = filter == null ? "outstanding" : filter.trim().toLowerCase(Locale.ROOT);
        return d.invoices.stream().filter(i -> switch (f) {
                    case "all" -> true;
                    case "draft" -> "DRAFT".equals(i.getStatus());
                    case "overdue" -> isOverdue(i.getStatus(), i.balance(), i.getDueDate(), d.today);
                    case "credit-needed" -> i.isCreditNoteRequired();
                    case "paid" -> "PAID".equals(i.getStatus()) || "CREDITED".equals(i.getStatus());
                    default -> !"DRAFT".equals(i.getStatus()) && i.balance().signum() > 0;
                })
                .map(i -> {
                    boolean late = isOverdue(i.getStatus(), i.balance(), i.getDueDate(), d.today);
                    return new InvoiceRow(i.getId(), i.getClientId(), d.clientName(i.getClientId()), i.getInvoiceNumber(), i.getDescription(),
                            i.getInvoiceDate(), i.getDueDate(), i.getSubtotal(), i.getVatAmount(), i.getTotal(), i.getAmountPaid(), i.balance(),
                            i.getStatus(), i.getSentAt(), i.getPaidAt(), i.getCreditedAmount(), i.refundDue(), i.isCreditNoteRequired(),
                            i.getCreditNoteReason(), late, late ? daysBetween(i.getDueDate(), d.today) : 0);
                }).toList();
    }

    // ── Reports ──────────────────────────────────────────────────────────────

    public static final List<ReportInfo> CATALOGUE = List.of(
            new ReportInfo("funnel", "Application funnel", "Where the applications received in the period stand today.", "Pipeline and sourcing", true),
            new ReportInfo("sources", "Where placements come from", "For each source: applications, how many were shortlisted, submitted and placed.", "Pipeline and sourcing", true),
            new ReportInfo("time-to-fill", "Time to fill", "How long roles filled in the period took, from opening to filling.", "Pipeline and sourcing", true),
            new ReportInfo("placements", "Placements and fees", "Every placement made in the period with the fee earned and where the fee came from.", "Placements and revenue", true),
            new ReportInfo("billing-by-client", "Billing by client", "For each client: what was invoiced in the period, credited, paid, and what is still owed.", "Placements and revenue", true),
            new ReportInfo("guarantees", "Guarantee watch", "Placements still inside their guarantee period, soonest to end first.", "Placements and revenue", false),
            new ReportInfo("receivables", "Money owed (ageing)", "What each client owes, by how late it is.", "Money", false),
            new ReportInfo("compliance", "Compliance exceptions", "Missing or expiring agreements and consents that put submissions at risk.", "Compliance", false));

    @Transactional(readOnly = true)
    public ReportTable report(TenantId tenantId, String type, LocalDate from, LocalDate to) {
        Data d = new Data(tenantId.getValue());
        LocalDate end = to != null ? to : d.today;
        LocalDate start = from != null ? from : end.minusDays(89);
        if (start.isAfter(end)) throw new HandyFlowException("The start date is after the end date", HttpStatus.BAD_REQUEST, "INVALID_RANGE");
        return switch (type == null ? "" : type) {
            case "funnel" -> funnel(d, start, end);
            case "sources" -> sources(d, start, end);
            case "time-to-fill" -> timeToFill(d, start, end);
            case "placements" -> placements(d, start, end);
            case "billing-by-client" -> billingByClient(d, start, end);
            case "guarantees" -> guarantees(d);
            case "receivables" -> receivables(d);
            case "compliance" -> compliance(d);
            default -> throw new HandyFlowException("Unknown report: " + type, HttpStatus.BAD_REQUEST, "UNKNOWN_REPORT");
        };
    }

    private static boolean inRange(LocalDate x, LocalDate a, LocalDate b) { return x != null && !x.isBefore(a) && !x.isAfter(b); }
    private static Column col(String key, String label, String type) { return new Column(key, label, type); }
    private static List<Object> row(Object... cells) { return Arrays.asList(cells); }
    private static String range(LocalDate a, LocalDate b) { return a + " to " + b; }

    private ReportTable funnel(Data d, LocalDate a, LocalDate b) {
        List<RecAgencyApplication> apps = d.applications.stream().filter(x -> inRange(d.day(x.getCreatedAt()), a, b)).toList();
        Map<UUID, RecAgencyPlacement> byId = d.placements.stream().collect(Collectors.toMap(RecAgencyPlacement::getId, p -> p));
        long placed = apps.stream().filter(x -> x.getPlacementId() != null && byId.get(x.getPlacementId()) != null && WON.contains(byId.get(x.getPlacementId()).getStage())).count();
        long total = apps.size();
        List<List<Object>> rows = new ArrayList<>();
        for (String st : List.of("APPLIED", "SCREENING", "SHORTLISTED", "SUBMITTED", "REJECTED", "WITHDRAWN")) {
            long n = apps.stream().filter(x -> st.equals(x.getStage())).count();
            rows.add(row(label(st), n, percent(n, total)));
        }
        rows.add(row("Of those submitted: placed", placed, percent(placed, total)));
        return new ReportTable("funnel", "Application funnel", "Applications received " + range(a, b) + ", by where they stand today.",
                List.of(col("stage", "Stage", "TEXT"), col("count", "Applications", "NUMBER"), col("pct", "Share of all", "PERCENT")), rows, row("All applications", total, null));
    }

    private static String label(String stage) {
        return switch (stage) {
            case "APPLIED" -> "Waiting to be screened";
            case "SCREENING" -> "Being screened";
            case "SHORTLISTED" -> "Shortlisted";
            case "SUBMITTED" -> "Submitted to the client";
            case "REJECTED" -> "Rejected";
            case "WITHDRAWN" -> "Withdrawn";
            default -> stage;
        };
    }

    private ReportTable sources(Data d, LocalDate a, LocalDate b) {
        Map<UUID, RecAgencyPlacement> byId = d.placements.stream().collect(Collectors.toMap(RecAgencyPlacement::getId, p -> p));
        Map<String, long[]> by = new TreeMap<>();
        for (RecAgencyApplication x : d.applications) {
            if (!inRange(d.day(x.getCreatedAt()), a, b)) continue;
            RecAgencyCandidate c = d.candidates.get(x.getCandidateId());
            String src = x.getSource() != null ? x.getSource() : (c != null && c.getSource() != null ? c.getSource() : "UNKNOWN");
            long[] n = by.computeIfAbsent(src, k -> new long[4]);
            n[0]++;
            if ("SHORTLISTED".equals(x.getStage()) || "SUBMITTED".equals(x.getStage())) n[1]++;
            if ("SUBMITTED".equals(x.getStage())) n[2]++;
            RecAgencyPlacement p = x.getPlacementId() == null ? null : byId.get(x.getPlacementId());
            if (p != null && WON.contains(p.getStage())) n[3]++;
        }
        List<List<Object>> rows = new ArrayList<>();
        long[] sum = new long[4];
        by.forEach((k, n) -> { rows.add(row(k.charAt(0) + k.substring(1).toLowerCase(Locale.ROOT).replace('_', ' '), n[0], n[1], n[2], n[3], percent(n[3], n[0]))); for (int i = 0; i < 4; i++) sum[i] += n[i]; });
        return new ReportTable("sources", "Where placements come from", "Applications received " + range(a, b) + ", by source.",
                List.of(col("source", "Source", "TEXT"), col("apps", "Applications", "NUMBER"), col("short", "Shortlisted or further", "NUMBER"),
                        col("sub", "Submitted", "NUMBER"), col("placed", "Placed", "NUMBER"), col("rate", "Placed per application", "PERCENT")),
                rows, row("All sources", sum[0], sum[1], sum[2], sum[3], percent(sum[3], sum[0])));
    }

    private ReportTable timeToFill(Data d, LocalDate a, LocalDate b) {
        List<List<Object>> rows = new ArrayList<>();
        long total = 0; int n = 0;
        for (RecAgencyRequisition r : d.requisitions.values().stream().sorted(Comparator.comparing(RecAgencyRequisition::getCreatedAt)).toList()) {
            LocalDate filled = d.day(r.getFilledAt());
            if (!"FILLED".equals(r.getStatus()) || !inRange(filled, a, b)) continue;
            long days = daysBetween(d.day(r.getCreatedAt()), filled);
            rows.add(row(r.getRequisitionNumber(), r.getTitle(), d.clientName(r.getClientId()), d.day(r.getCreatedAt()), filled, days));
            total += days; n++;
        }
        return new ReportTable("time-to-fill", "Time to fill", "Roles filled " + range(a, b) + ".",
                List.of(col("no", "Role no.", "TEXT"), col("title", "Role", "TEXT"), col("client", "Client", "TEXT"), col("opened", "Opened", "DATE"),
                        col("filled", "Filled", "DATE"), col("days", "Days to fill", "NUMBER")),
                rows, row("Average", null, null, null, null, n == 0 ? 0 : Math.round(total * 10.0 / n) / 10.0));
    }

    private ReportTable placements(Data d, LocalDate a, LocalDate b) {
        List<List<Object>> rows = new ArrayList<>();
        BigDecimal fees = BigDecimal.ZERO, salary = BigDecimal.ZERO;
        for (RecAgencyPlacement p : d.placements.stream().filter(x -> x.getPlacedAt() != null).sorted(Comparator.comparing(RecAgencyPlacement::getPlacedAt)).toList()) {
            LocalDate on = d.day(p.getPlacedAt());
            if (!inRange(on, a, b)) continue;
            rows.add(row(on, d.candidateName(p.getCandidateId()), d.roleTitle(p.getRequisitionId()), d.clientName(p.getClientId()), p.getOfferedSalary(),
                    p.getPlacementFeePct(), p.getPlacementFeeAmount(), sourceLabel(p.getFeeSource()), p.getStage().replace('_', ' ').toLowerCase(Locale.ROOT)));
            fees = fees.add(nz(p.getPlacementFeeAmount())); salary = salary.add(nz(p.getOfferedSalary()));
        }
        return new ReportTable("placements", "Placements and fees", "Placements made " + range(a, b) + ". Includes any that later failed their guarantee.",
                List.of(col("on", "Placed on", "DATE"), col("candidate", "Candidate", "TEXT"), col("role", "Role", "TEXT"), col("client", "Client", "TEXT"),
                        col("salary", "Offered salary", "MONEY"), col("pct", "Fee %", "NUMBER"), col("fee", "Fee", "MONEY"), col("src", "Fee from", "TEXT"), col("status", "Status", "TEXT")),
                rows, row("Total", null, null, null, salary, null, fees, null, null));
    }

    private static String sourceLabel(String s) {
        if (s == null) return "Not recorded";
        return switch (s) { case "AGREEMENT" -> "Agreement"; case "CLIENT" -> "Client rate"; case "AGENCY_DEFAULT" -> "Agency default"; default -> s; };
    }

    private ReportTable billingByClient(Data d, LocalDate a, LocalDate b) {
        Map<UUID, BigDecimal[]> by = new LinkedHashMap<>();
        for (RecAgencyInvoice i : d.invoices) {
            if ("DRAFT".equals(i.getStatus()) || !inRange(i.getInvoiceDate(), a, b)) continue;
            BigDecimal[] n = by.computeIfAbsent(i.getClientId(), k -> new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO});
            n[0] = n[0].add(i.getTotal()); n[1] = n[1].add(i.getCreditedAmount()); n[2] = n[2].add(i.getAmountPaid()); n[3] = n[3].add(i.balance());
        }
        List<List<Object>> rows = new ArrayList<>();
        BigDecimal[] sum = {BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO};
        by.entrySet().stream().sorted(Comparator.comparing(e -> d.clientName(e.getKey()))).forEach(e -> {
            BigDecimal[] n = e.getValue();
            rows.add(row(d.clientName(e.getKey()), n[0], n[1], n[2], n[3]));
            for (int i = 0; i < 4; i++) sum[i] = sum[i].add(n[i]);
        });
        return new ReportTable("billing-by-client", "Billing by client", "Invoices dated " + range(a, b) + ", excluding drafts.",
                List.of(col("client", "Client", "TEXT"), col("invoiced", "Invoiced", "MONEY"), col("credited", "Credited", "MONEY"), col("paid", "Paid", "MONEY"), col("owing", "Still owed", "MONEY")),
                rows, row("Total", sum[0], sum[1], sum[2], sum[3]));
    }

    private ReportTable guarantees(Data d) {
        List<List<Object>> rows = new ArrayList<>();
        BigDecimal fees = BigDecimal.ZERO;
        for (RecAgencyPlacement p : d.placements.stream().filter(x -> "PLACED".equals(x.getStage()) && x.getGuaranteeEndsAt() != null && !x.getGuaranteeEndsAt().isBefore(d.today))
                .sorted(Comparator.comparing(RecAgencyPlacement::getGuaranteeEndsAt)).toList()) {
            rows.add(row(d.candidateName(p.getCandidateId()), d.roleTitle(p.getRequisitionId()), d.clientName(p.getClientId()), d.day(p.getPlacedAt()),
                    p.getGuaranteeEndsAt(), daysBetween(d.today, p.getGuaranteeEndsAt()), p.getPlacementFeeAmount()));
            fees = fees.add(nz(p.getPlacementFeeAmount()));
        }
        return new ReportTable("guarantees", "Guarantee watch", "Placements still inside their guarantee on " + d.today + ". If the candidate leaves before the end date, use Guarantee failed on the placement.",
                List.of(col("candidate", "Candidate", "TEXT"), col("role", "Role", "TEXT"), col("client", "Client", "TEXT"), col("placed", "Placed on", "DATE"),
                        col("ends", "Guarantee ends", "DATE"), col("left", "Days left", "NUMBER"), col("fee", "Fee at risk", "MONEY")),
                rows, row("Total at risk", null, null, null, null, null, fees));
    }

    private ReportTable receivables(Data d) {
        Map<UUID, BigDecimal[]> by = new LinkedHashMap<>();
        for (RecAgencyInvoice i : d.invoices) {
            if ("DRAFT".equals(i.getStatus()) || i.balance().signum() <= 0) continue;
            String bucket = ageingBucket(i.getDueDate(), d.today);
            int idx = Arrays.asList(AGEING_BUCKETS).indexOf(bucket);
            BigDecimal[] n = by.computeIfAbsent(i.getClientId(), k -> zeros(5));
            n[idx] = n[idx].add(i.balance());
        }
        List<List<Object>> rows = new ArrayList<>();
        BigDecimal[] sum = zeros(5);
        by.entrySet().stream().sorted(Comparator.comparing(e -> d.clientName(e.getKey()))).forEach(e -> {
            BigDecimal[] n = e.getValue();
            BigDecimal t = Arrays.stream(n).reduce(BigDecimal.ZERO, BigDecimal::add);
            rows.add(row(d.clientName(e.getKey()), n[0], n[1], n[2], n[3], n[4], t));
            for (int i = 0; i < 5; i++) sum[i] = sum[i].add(n[i]);
        });
        BigDecimal grand = Arrays.stream(sum).reduce(BigDecimal.ZERO, BigDecimal::add);
        List<Column> cols = new ArrayList<>(List.of(col("client", "Client", "TEXT")));
        for (String bkt : AGEING_BUCKETS) cols.add(col(bkt, bkt, "MONEY"));
        cols.add(col("total", "Total owed", "MONEY"));
        return new ReportTable("receivables", "Money owed (ageing)", "What clients owe on " + d.today + " on sent invoices, net of credit notes and payments.",
                cols, rows, row("Total", sum[0], sum[1], sum[2], sum[3], sum[4], grand));
    }

    private static BigDecimal[] zeros(int n) { BigDecimal[] z = new BigDecimal[n]; Arrays.fill(z, BigDecimal.ZERO); return z; }

    private ReportTable compliance(Data d) {
        List<RecAgencyCandidateConsent> consents = consentRepo.findAllForTenant(d.tenant);
        List<List<Object>> rows = new ArrayList<>();
        Set<UUID> activeCandidates = d.applications.stream().filter(x -> OPEN_APPLICATION.contains(x.getStage())).map(RecAgencyApplication::getCandidateId).collect(Collectors.toCollection(LinkedHashSet::new));
        for (UUID id : activeCandidates) {
            if (!hasValidConsent(consents, id, d.today)) rows.add(row("No valid agreement from candidate", d.candidateName(id), "Has an open application but has not agreed to the agency sharing their details", null));
        }
        for (RecAgencyCandidateConsent c : consents) {
            if (c.isValidOn(d.today) && within(c.getExpiresOn(), d.today, EXPIRY_WARNING_DAYS) && !hasLaterValidConsent(consents, c.getCandidateId(), d.today)) {
                rows.add(row("Candidate agreement ending", d.candidateName(c.getCandidateId()), c.getPurpose().equals("TALENT_DATABASE") ? "Keeping their details on file" : "Sharing their details with clients", c.getExpiresOn()));
            }
        }
        for (RecAgencyClientAgreement ag : agreementRepo.findAllForTenant(d.tenant)) {
            if (ag.isInForce(d.today) && within(ag.getValidTo(), d.today, EXPIRY_WARNING_DAYS)) rows.add(row("Client agreement ending", d.clientName(ag.getClientId()), ag.getTitle(), ag.getValidTo()));
        }
        for (RecAgencyClient c : d.clients.values()) {
            boolean any = agreementRepo.findForClient(d.tenant, c.getId()).stream().anyMatch(ag -> ag.isInForce(d.today));
            boolean hasRoles = d.requisitions.values().stream().anyMatch(r -> r.getClientId().equals(c.getId()) && "OPEN".equals(r.getStatus()));
            if (hasRoles && !any) rows.add(row("No agreement in force", c.getTradingName(), "Has open roles but no signed agreement in force", null));
        }
        return new ReportTable("compliance", "Compliance exceptions", "Checked on " + d.today + ".",
                List.of(col("issue", "Issue", "TEXT"), col("who", "Who or what", "TEXT"), col("detail", "Detail", "TEXT"), col("date", "Date", "DATE")), rows, row("Exceptions", (long) rows.size(), null, null));
    }

    /** CSV of a report table, cells formatted plainly (numbers unformatted so a spreadsheet can use them). */
    public static String toCsv(ReportTable t) {
        StringBuilder sb = new StringBuilder();
        sb.append(t.columns().stream().map(c -> csv(c.label())).collect(Collectors.joining(","))).append("\r\n");
        for (List<Object> r : t.rows()) sb.append(r.stream().map(RecruitmentAgencyReportService::cell).collect(Collectors.joining(","))).append("\r\n");
        if (t.totals() != null) sb.append(t.totals().stream().map(RecruitmentAgencyReportService::cell).collect(Collectors.joining(","))).append("\r\n");
        return sb.toString();
    }

    private static String cell(Object o) { return o == null ? "" : csv(o instanceof BigDecimal b ? b.toPlainString() : o.toString()); }

    /** Quotes a cell, and defuses anything a spreadsheet would run as a formula. */
    static String csv(String s) {
        String v = s == null ? "" : s;
        if (!v.isEmpty() && "=+-@\t\r".indexOf(v.charAt(0)) >= 0 && !v.matches("-?\\d+(\\.\\d+)?")) v = "'" + v;
        return "\"" + v.replace("\"", "\"\"") + "\"";
    }
}
