# External Auditor — market and standards scan (2026-12-09)

Purpose: check whether the roadmap in `02-GAP-REGISTER-AND-ROADMAP.md` covers what external-audit software commonly offers and what South African practice expects.

**How reliable this is.** It comes from vendor web pages, review sites and regulator pages found by web search on the date above, not from product trials. Vendors describe themselves favourably, and plans and prices were not verified. Standards and regulator points are labels for planning only; counsel or an accountant must confirm what applies to a given firm (standing rule). Nothing here is a conformity claim.

## What the market offers (by vendor, as they describe themselves)

| Vendor | Offers (summarised) |
|---|---|
| Caseware (Cloud, Working Papers, IDEA, SQM) | Cloud engagement file, PBC requests tied to engagement status, roll-forward of the prior year, trial balance linkage with Excel, data extraction and matching, analytic tests that can generate attribute samples, group audit, folder lock-down, archiving and document management, firm template management, a separate quality management product, AI assistant |
| Thomson Reuters | PPC audit methodology (also delivered inside Fieldguide), electronic confirmations of 100+ types through a network of validated responders |
| Fieldguide | Engagement setup, risk assessment, statistical sampling, client request tracking, workpaper review, quality sign-offs, AI document review and testing agents |
| Suralink | Dynamic PBC list on a client portal, templates and year-to-year rollover, file hosting with audit trail, workpaper preparation and review, financial statement tie-out, AI features |
| Inflo | Data ingestion and standardising, transaction exploration, risk-criteria detection, automated sample selection, variance (flux) analysis with client commentary, workpapers, quality management, Excel and Word add-in, AI-assisted trial balance mapping |
| MindBridge | Full-population journal entry testing with risk scoring, sample stratification by risk, related-party and revenue analytics, AI account mapping |
| AuditFile | Trial balance upload through to generated financial statements, fraud-indicator algorithms, cloud workpapers for CPA firms |

## South African practice points (planning labels, to be confirmed by counsel)

- **Quality management.** ISQM 1 and ISQM 2 are adopted by the IRBA, effective 15 December 2022 in South Africa. ISQM 1 requires acceptance and continuance policies for client relationships and engagements. The IRBA also published rules (Gazette 24 November 2023) covering, among other things, engagement quality reviewers and the **assembly and retention of audit documentation: final file assembled within 60 calendar days of the engagement report, retained a minimum number of years** (the retention wording was cut off in what I read; confirm). The effective dates of the rules need confirming from the Gazette.
- **Transparency reports** are required of firms auditing publicly traded entities (SAAPS 7).
- **Joint audits** have an IRBA guide for registered auditors (revised May 2024); a South African feature few global tools handle.
- **CIPC filing.** Audited annual financial statements must be filed with the annual return in iXBRL for companies that need an audit; GRAP entities have their own iXBRL notice (from 1 October 2021). A financial-statement or tagging feature would need this.

## Coverage matrix: market feature vs our roadmap

Status: **Built** (0525–0577), **Planned** (step in the roadmap), **Missing** (not in the roadmap), **Later** (roadmap H or beyond).

| Market feature | Status | Where |
|---|---|---|
| Client invitation and portal, evidence requests, queries | Built | existing module + A steps |
| Firm, offices, staff roles, client register, entities | Built | 0577 |
| Acceptance and continuance | Planned | C |
| Independence declarations | Planned | C |
| Engagement lifecycle, team, maker-checker | Planned | C |
| Materiality, risk assessment, audit programme, account mapping | Planned | D |
| PBC firm view and checklist, evidence index, versions | Planned | E |
| Workpapers, review notes, sign-off, locked state | Planned | E |
| Judgmental sampling | Planned | E |
| **Statistical sampling and attribute samples** | **Missing** (E has judgmental only) | add to E after judgmental |
| TB and GL import snapshots, lead schedules | Planned | F |
| Journal entry tests | Planned | F |
| **Flux / variance analysis with client commentary** | **Missing** | add to F |
| **Full-population analytics and risk scoring** | Later | H |
| Misstatements, management responses, representation letters, report approval | Planned | G |
| Quality management (ISQM) | Later | H |
| Group audit | Later | H |
| AI assistance | Later | H |
| **Engagement letters** | **Missing** | add to C |
| **Engagement quality review (ISQM 2) as its own sign-off** | **Missing** | add to G |
| **Roll-forward of the prior-year file, request lists and templates** | **Missing** | add to C/E (large time saver, every vendor has it) |
| **Methodology and template library (firm programmes, workpaper templates, versioned)** | **Missing** (D has the programme only per engagement) | add before D |
| **External confirmations (bank, debtor, creditor)** | **Missing** | add to E |
| **File assembly, archive lock and retention date** | **Missing** | add to G, design hooks in E |
| **Time, budget and fee tracking per engagement** | **Missing** | add after C |
| **Going concern and subsequent events** | **Missing** | add to G as checklists |
| **Disclosure checklist and financial statement drafting; iXBRL for CIPC** | **Missing** | decide separately (large) |
| **Tie-out and tick marks on documents** | **Missing** | add to E |
| **Imports from accounting packages** (not only files) | **Missing** | add to F; needs the package's own consent and API terms |
| **Excel and Word add-in** | **Missing** | later; decide if wanted |
| **Joint audit support** (South Africa) | **Missing** | later; confirm demand |
| **Firm transparency report data** | **Missing** | H |
| **Inspection readiness** (a view for regulator inspection of a file) | **Missing** | H |
| E-signatures on reports and letters | **Missing** | decide with G |

## Changes proposed to the roadmap

1. **Pull forward** (small, high value, every vendor has them): engagement letters and roll-forward in C; time and budget after C.
2. **Add to E:** confirmations, tie-out and tick marks, statistical sampling after judgmental.
3. **Add to F:** flux analysis; accounting-package imports.
4. **Add to G:** engagement quality review, going concern and subsequent events checklists, **file assembly with a lock and a retention date** (the audit trail already built for signed records fits).
5. **Add before D:** a firm-level methodology and template library, since programmes and workpaper templates should be versioned at firm level, not retyped per engagement.
6. **Decide separately:** financial statement drafting with iXBRL; Excel/Word add-in; joint audit; e-signatures.
7. **Keep in H:** full-population analytics and AI, quality management, group audit, transparency report, inspection readiness.

What the market does **not** need from us to compete on day one (judgement, not fact): AI agents, full-population analytics and group audit. Most firms in the target segment (small and mid-size) choose by how much of the routine work is removed: PBC, roll-forward, workpapers with review, and file assembly.

## Sources

- Caseware: caseware.com product pages (Audit, Working Papers, Cloud); docs.caseware.com Audit index.
- Thomson Reuters: tax.thomsonreuters.com audit software page; thomsonreuters.com post on the Fieldguide partnership (19 November 2025).
- Fieldguide: Software Advice and Capterra profiles; accountingtoday.com on its AI testing agent.
- Suralink: suralink.com/technology; G2 and Capterra pages.
- Inflo: cpaireland.ie software showcase; yespress.io/inflo.md; freedom251.com/apps/inflo.
- MindBridge: mindbridge.ai journal entry testing pages and release notes.
- AuditFile: SourceForge and Slashdot comparison pages.
- IRBA: Gazette 49757 notice 512 (24 November 2023), IRBA QM standards pages, Staff Audit Practice Alert 10 (acceptance and continuance), SAAPS 7, Joint Audit Engagements guide (May 2024), COVID-19 file assembly communique (2020).
- CIPC: gov.za customer notices on iXBRL submission (2020, 2021, 2023) and XBRL.org posts.
