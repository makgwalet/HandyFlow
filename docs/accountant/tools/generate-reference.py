#!/usr/bin/env python3
"""
Regenerates the parts of the Accountant documentation that come straight from the code, so they cannot drift:

  docs/accountant/04-API-REFERENCE.md          every endpoint: method, path, permission, summary
  the <!--GEN:...--> blocks inside
    docs/accountant/03-DATA-MODEL.md            table dictionary (columns from the Flyway migrations)
    docs/accountant/05-PERMISSIONS-AND-ACCESS.md permission catalogue (name, area, sensitivity, meaning, endpoints)
    docs/accountant/10-TESTING.md                test inventory (classes, number of tests, whether they need Maven)

Run from the repository root:   python3 docs/accountant/tools/generate-reference.py
Add --check to fail (exit 1) when a generated file is out of date, for use in a review or CI step.

It only reads source files. It needs no database, no Maven and no network.
"""
import glob
import os
import re
import sys
from collections import OrderedDict, defaultdict

ROOT = os.getcwd()
API = os.path.join(ROOT, "platform/src/main/java/za/co/handyflow/platform/accountant/api")
MIG = os.path.join(ROOT, "platform/src/main/resources/db/migration")
DOCS = os.path.join(ROOT, "docs/accountant")

# ---------------------------------------------------------------------------------------------------------------
# Hand-written meaning for each controller (the code has no one-line description of them) and for each table.
# If a controller or table is added and missing here, the generator prints a warning and still lists it.
# ---------------------------------------------------------------------------------------------------------------
CONTROLLER_TITLES = OrderedDict([
    ("AccountantController", "Practice core: profile, dashboard, clients, deadlines, time, fee notes, payments, journals, chart of accounts"),
    ("AccountantAccessController", "Client assignment, engagements (financial years) and sign-off"),
    ("AccDocumentRequestController", "Document requests to clients"),
    ("AccWorkpaperController", "Workpaper folders, files, review and audit log"),
    ("PracticeServiceController", "Engagement letters, recurring services, practice workload, WIP, profitability, needs attention and trends"),
    ("AccountantGroupController", "Client groups and the group statement"),
    ("AccountantLinkController", "Ownership and director links between clients and people"),
    ("AccountantBranchController", "Branches (offices)"),
    ("AccountantLifecycleController", "Client engagement lifecycle"),
    ("AccountantDocumentChecklistController", "Document checklist and suggestions"),
    ("AccountantPeriodController", "Closing and reopening client months"),
    ("AccountantTaxRuleController", "Tax rule versions and approval; tax invoice switch"),
    ("AccountantTaxDocumentController", "Tax invoices and credit notes"),
    ("AccountantDocumentController", "Printed documents (PDF): tax documents, statements, receipts, engagement letters, trial balances"),
    ("AccountantRiskController", "Suggested client risk rating and recorded assessments"),
    ("AccountantRiskRuleController", "Versioned risk rules, approval and compliance officer"),
    ("AccountantFicaProfileController", "FICA risk profile, PEP checks, accountable-institution setting"),
    ("AccountantUsageController", "Usage metering report"),
    ("AccountantPortalAuthController", "Client portal: register and login"),
    ("AccountantPortalDataController", "Client portal: data a portal user can see"),
])

TABLE_PURPOSE = {
    "accountant_profiles": ("Practice profile", "The practice's own details: name, practice number, VAT number, address, bank details, letterhead."),
    "acc_clients": ("Clients", "One row per client of the practice. Also carries `group_id` (V1085) and `branch_id` (V1091)."),
    "acc_client_assignments": ("Clients", "Which staff member is assigned to which client. Drives who can see a client without `ACCOUNTANT_ALL_CLIENTS`."),
    "acc_client_groups": ("Clients", "A family, holding structure or person with their company and trust (V1085)."),
    "acc_client_links": ("Clients", "Ownership and director links: shareholder, director, trustee, beneficiary, member, partner (V1086). Names only, no ID numbers."),
    "acc_branches": ("Clients", "Offices of the practice (V1091). Does not restrict visibility."),
    "acc_client_lifecycle": ("Clients", "Current lifecycle stage per client (V1090). No row means ACTIVE, or CLOSED if the client was already inactive."),
    "acc_client_lifecycle_events": ("Clients", "Every lifecycle move: from, to, reason, who, when, override flag and what was outstanding (V1090)."),
    "acc_engagements": ("Engagement and review", "One row per client per financial year: OPEN, PREPARED, REVIEWED, SIGNED_OFF with preparer, reviewer and signer."),
    "acc_engagement_events": ("Engagement and review", "History of every engagement transition, including reopen reasons."),
    "acc_practice_letters": ("Engagement and review", "Engagement letters and other practice letters, with their acceptance state."),
    "acc_service_schedules": ("Recurring work", "Recurring services (bookkeeping, VAT returns, payroll and so on) with frequency and fee."),
    "acc_service_runs": ("Recurring work", "Each due occurrence of a schedule. Bills nothing by itself; billing is a separate, permissioned step."),
    "acc_time_entries": ("Time and billing", "Staff time per client, billable or not, with the status BILLED once put on a fee note."),
    "acc_fee_notes": ("Time and billing", "Fee notes (the practice's billing document). Statuses DRAFT, SENT, PARTIAL, PAID, OVERDUE, WRITTEN_OFF."),
    "acc_fee_note_lines": ("Time and billing", "Lines on a fee note."),
    "acc_fee_note_sequences": ("Time and billing", "Atomic counter behind FN-YYYY-NNNNN numbers."),
    "acc_payments_received": ("Time and billing", "Payments recorded against a fee note."),
    "acc_billing_settings": ("Time and billing", "Per-practice billing flags, including the VAT registration confirmation and the tax invoice switch (V1089)."),
    "acc_tax_deadlines": ("Compliance", "Tax and statutory deadlines per client (VAT201, EMP201, EMP501, ITR14, ITR12, IRP6, CIPC) with reminder flags."),
    "acc_document_requests": ("Compliance", "Requests to a client for documents or information, with due date and completion."),
    "acc_fica_documents": ("FICA", "Identity and verification documents per client, with verified status and expiry."),
    "acc_fica_profiles": ("FICA", "Structured FICA risk profile per client (V1093)."),
    "acc_fica_person_checks": ("FICA", "PEP check per person linked to a client (V1093)."),
    "acc_fica_profile_events": ("FICA", "Append-only history of every profile save, check and review (V1093)."),
    "acc_fica_settings": ("FICA", "Whether the practice has confirmed it is an accountable institution (V1093)."),
    "acc_risk_rule_sets": ("Risk rules", "Numbered versions of the client-risk rules with life cycle and effective date (V1094)."),
    "acc_risk_rule_weights": ("Risk rules", "Points per factor for each rule set, the Medium and High thresholds and the country list (V1094)."),
    "acc_risk_rule_events": ("Risk rules", "Who proposed, submitted, approved or rejected each rule set, and when (V1094)."),
    "acc_risk_settings": ("Risk rules", "The named compliance officer for the practice (V1094)."),
    "acc_risk_assessments": ("Risk rules", "Recorded risk assessments. Immutable: a trigger refuses update and delete (V1094)."),
    "acc_tax_rule_sets": ("Tax rules and invoices", "Versioned tax rule sets, kinds DEADLINES and VAT_INVOICE, with approval details (V1088)."),
    "acc_tax_rule_events": ("Tax rules and invoices", "Event trail for tax rule sets (V1088)."),
    "acc_tax_documents": ("Tax rules and invoices", "Issued tax invoices and credit notes. Immutable once issued (V1089)."),
    "acc_tax_document_lines": ("Tax rules and invoices", "Lines of issued tax documents. Immutable (V1089)."),
    "acc_tax_document_sequences": ("Tax rules and invoices", "Counter behind TI-000001 and CN-000001 numbering (V1089)."),
    "acc_periods": ("Books of the client", "Month status (OPEN or LOCKED) per client."),
    "acc_period_events": ("Books of the client", "Every close and reopen of a client month, with reason (V1084)."),
    "acc_coa_accounts": ("Books of the client", "The client's own chart of accounts."),
    "prac_journals": ("Books of the client", "Journals prepared for a client's books. Renamed from acc_journals in V59."),
    "prac_journal_lines": ("Books of the client", "Lines of those journals. Recreated in V62."),
    "acc_workpaper_folders": ("Workpapers", "Folder tree per client and year."),
    "acc_workpaper_files": ("Workpapers", "Versioned workpaper files with review status. Soft-deleted, never removed."),
    "acc_workpaper_audit": ("Workpapers", "Audit log of every workpaper action; `note` added in V1081."),
    "acc_portal_access_grants": ("Client portal", "Which portal user may see which client."),
    "acc_attention_snapshots": ("Practice intelligence", "One row per practice per day of Needs-attention counts, for trends (V1087)."),
    "acc_usage_snapshots": ("Practice intelligence", "One row per practice per day of usage meters (V1092)."),
}
TABLE_GROUP_ORDER = ["Practice profile", "Clients", "Engagement and review", "Recurring work", "Time and billing", "Compliance",
                     "FICA", "Risk rules", "Tax rules and invoices", "Books of the client", "Workpapers", "Client portal",
                     "Practice intelligence"]

# Tables shared with the Accounting engine that the Accountant module reads or writes but does not own.
SHARED_TABLES = [
    ("acc_journal_entries / acc_journal_lines", "The practice's own general ledger. Fee note and payment postings go here, through the posting service."),
    ("acc_posting_failures", "Queue of ledger postings that could not happen, with a plain reason, for someone to clear."),
    ("acc_lock_dates / acc_lock_date_events", "The Accounting engine's lock date and its history. The Accountant module's own client months use `acc_periods`, not this."),
    ("acc_public_holidays", "Used by the deadline engine to move a due date off a weekend or holiday."),
]


def read(path):
    with open(path, encoding="utf8") as f:
        return f.read()


# ---------------------------------------------------------------------------------------------------------------
# Endpoints
# ---------------------------------------------------------------------------------------------------------------
def endpoints():
    out = []
    for f in sorted(glob.glob(API + "/*.java")):
        s = read(f)
        ctl = os.path.basename(f)[:-5]
        m = re.search(r'@RequestMapping\(\s*(?:value\s*=\s*)?"([^"]*)"', s)
        root = m.group(1) if m else ""
        cls = re.search(r'((?:@[A-Za-z]+(?:\((?:[^()]|\([^()]*\))*\))?\s*)+)public\s+class', s)
        class_auth = None
        if cls:
            pa = re.search(r'@PreAuthorize\(\s*"((?:[^"\\]|\\.)*)"', cls.group(1))
            class_auth = pa.group(1) if pa else None
        pat = re.compile(r'((?:\s*@[A-Za-z]+(?:\((?:[^()]|\([^()]*\))*\))?\s*)+)\s*public\s+[^{;=]*?\b(\w+)\s*\(')
        for mm in pat.finditer(s):
            ann = mm.group(1)
            mp = re.search(r'@(Get|Post|Put|Patch|Delete)Mapping(?:\(\s*(?:value\s*=\s*)?(?:"([^"]*)")?[^)]*\))?', ann)
            if not mp:
                continue
            pa = re.search(r'@PreAuthorize\(\s*"((?:[^"\\]|\\.)*)"', ann)
            raw = pa.group(1) if pa else (class_auth or "")
            sm = re.search(r'@Operation\(\s*summary\s*=\s*"((?:[^"\\]|\\.)*)"', ann)
            out.append(dict(ctl=ctl, verb=mp.group(1).upper(), path=root + (mp.group(2) or ""),
                            method=mm.group(2), raw=raw, summary=(sm.group(1) if sm else "")))
    return out


def authorities(raw):
    return re.findall(r"'([A-Z_]+)'", raw)


def auth_cell(raw):
    if not raw:
        return "public (rate limited)"
    names = authorities(raw)
    legacy = [n for n in names if n in ("ACCOUNTANT_WRITE", "ACCOUNTANT_READ")]
    current = [n for n in names if n not in legacy]
    cell = " or ".join(f"`{n}`" for n in current) if current else "`" + "`, `".join(legacy) + "`"
    if legacy and current:
        cell += " (legacy accepted)"
    return cell


def write_api_reference(eps):
    by = defaultdict(list)
    for e in eps:
        by[e["ctl"]].append(e)
    lines = []
    w = lines.append
    w("# Accountant: API reference")
    w("")
    w("> **Generated** from the controllers by `docs/accountant/tools/generate-reference.py`. Do not edit by hand: change the code, then run the script.")
    w("")
    w(f"{len(eps)} endpoints in {len(by)} controllers. All paths are relative to the host and start with `/api/v1/accountant`. "
      "Every response is wrapped as `ApiResponse<T>` (`success`, `data`, `message`). Errors come back as `HandyFlowException` with an HTTP status and a code "
      "(for example `SEGREGATION_OF_DUTIES`, `FILE_LOCKED`, `TAX_RULES_PENDING_APPROVAL`).")
    w("")
    w("## How to read the permission column")
    w("")
    w("- A name in backticks means the caller needs that authority. `or` means any one of the listed authorities is enough.")
    w("- *(legacy accepted)* means the old `ACCOUNTANT_WRITE` or `ACCOUNTANT_READ` is still accepted on that endpoint while roles are being migrated. "
      "See [05-PERMISSIONS-AND-ACCESS.md](05-PERMISSIONS-AND-ACCESS.md#retiring-the-legacy-permissions).")
    w("- Almost every endpoint that takes a client id also checks that the caller may see **that client** (assignment or `ACCOUNTANT_ALL_CLIENTS`), "
      "independent of the permission. A caller without access gets 403 `CLIENT_NOT_ASSIGNED`.")
    w("- `PORTAL_USER` is the authority of a client-portal login, not a staff permission.")
    w("")
    w("## Contents")
    w("")
    for c in CONTROLLER_TITLES:
        if c in by:
            w(f"- [{CONTROLLER_TITLES[c]}](#{anchor(CONTROLLER_TITLES[c])}) ({len(by[c])})")
    for c in by:
        if c not in CONTROLLER_TITLES:
            print(f"WARNING: controller {c} has no entry in CONTROLLER_TITLES", file=sys.stderr)
            w(f"- [{c}](#{anchor(c)}) ({len(by[c])})")
    w("")
    order = [c for c in CONTROLLER_TITLES if c in by] + [c for c in by if c not in CONTROLLER_TITLES]
    for c in order:
        title = CONTROLLER_TITLES.get(c, c)
        w(f"## {title}")
        w("")
        w(f"Controller: `{c}`")
        w("")
        w("| Method | Path | Permission | What it does |")
        w("|---|---|---|---|")
        for e in by[c]:
            path = e["path"].replace("/api/v1/accountant", "") or "/"
            w(f"| {e['verb']} | `{path}` | {auth_cell(e['raw'])} | {e['summary'].replace('|', '/') or '(no summary in code)'} |")
        w("")
    return "\n".join(lines) + "\n"


def anchor(title):
    a = title.lower()
    a = re.sub(r"[^a-z0-9 \-]", "", a)
    return a.replace(" ", "-")


# ---------------------------------------------------------------------------------------------------------------
# Permissions
# ---------------------------------------------------------------------------------------------------------------
def permission_catalogue(eps):
    desc = {}
    meta = {}
    for f in sorted(glob.glob(MIG + "/V*.sql")):
        s = read(f)
        for m in re.finditer(r"'(ACCOUNTANT_[A-Z_]+)'\s*,\s*'((?:[^']|'')*)'\)", s):
            desc.setdefault(m.group(1), m.group(2).replace("''", "'"))
        for m in re.finditer(r"\(\s*'(ACCOUNTANT_[A-Z_]+)'\s*,\s*'accountant'\s*,\s*(NULL|'[a-z_]+')\s*,\s*'([A-Z_]+)'\s*,\s*'([A-Z]+)'", s):
            meta[m.group(1)] = (m.group(2).strip("'") if m.group(2) != "NULL" else "-", m.group(3), m.group(4))
    uses = defaultdict(int)
    for e in eps:
        for n in authorities(e["raw"]):
            uses[n] += 1
    names = sorted(set(desc) | set(meta) | {n for n in uses if n.startswith("ACCOUNTANT_")})
    rows = []
    for n in names:
        res, verb, sens = meta.get(n, ("?", "?", "?"))
        rows.append((n, res, verb, sens, desc.get(n, "Created before the V1082 split; see the base accountant migrations."), uses.get(n, 0)))
    lines = ["| Permission | Area | Sensitivity | What it allows | Endpoints |", "|---|---|---|---|---|"]
    for n, res, verb, sens, d, u in rows:
        area = res if res != "-" else verb.lower()
        lines.append(f"| `{n}` | {area} | {sens} | {d} | {u} |")
    return "\n".join(lines), len(rows)


# ---------------------------------------------------------------------------------------------------------------
# Data dictionary
# ---------------------------------------------------------------------------------------------------------------
def parse_tables():
    tabs = OrderedDict()
    files = sorted(glob.glob(MIG + "/V*.sql"), key=lambda p: int(re.match(r"V(\d+)", os.path.basename(p)).group(1)))
    for f in files:
        base = os.path.basename(f)
        ver = base[:base.index("__")]
        s = read(f)
        for m in re.finditer(r"CREATE TABLE(?: IF NOT EXISTS)?\s+(acc_\w+|prac_\w+|accountant_\w+)\s*\((.*?)\n\);", s, re.S | re.I):
            name = m.group(1).lower()
            cols = OrderedDict()
            for line in m.group(2).split("\n"):
                l = line.strip().rstrip(",")
                if not l or l.startswith("--") or re.match(r"(CONSTRAINT|PRIMARY|UNIQUE|FOREIGN|CHECK|EXCLUDE)\b", l, re.I):
                    continue
                mm = re.match(r"(\w+)\s+([A-Za-z]+(?:\([\d, ]+\))?(?:\s+WITH(?:OUT)? TIME ZONE)?)", l)
                if mm and mm.group(1).upper() not in ("PRIMARY", "UNIQUE", "CHECK"):
                    notnull = " NOT NULL" if re.search(r"\bNOT NULL\b", l, re.I) else ""
                    cols[mm.group(1)] = mm.group(2).upper() + notnull
            if name not in tabs:
                tabs[name] = dict(created=ver, cols=cols)
            else:
                tabs[name]["cols"].update(cols)
        for m in re.finditer(r"ALTER TABLE\s+(?:IF EXISTS\s+)?(acc_\w+|prac_\w+|accountant_\w+)\s+ADD COLUMN(?: IF NOT EXISTS)?\s+(\w+)\s+([A-Za-z]+(?:\([\d, ]+\))?)", s, re.I):
            t = m.group(1).lower()
            if t in tabs:
                tabs[t]["cols"][m.group(2)] = m.group(3).upper() + f" (added {ver})"
        for m in re.finditer(r"ALTER TABLE\s+(?:IF EXISTS\s+)?(acc_\w+)\s+RENAME TO\s+(prac_\w+)", s, re.I):
            a, b = m.group(1).lower(), m.group(2).lower()
            if a in tabs and b not in tabs:
                tabs[b] = dict(created=tabs[a]["created"] + f", renamed {ver}", cols=tabs[a]["cols"])
    return tabs


def data_dictionary():
    tabs = parse_tables()
    groups = defaultdict(list)
    missing = []
    for t, (g, d) in TABLE_PURPOSE.items():
        if t not in tabs:
            missing.append(t)
            continue
        groups[g].append(t)
    out = []
    n = 0
    for g in TABLE_GROUP_ORDER:
        if not groups.get(g):
            continue
        out.append(f"### {g}")
        out.append("")
        for t in groups[g]:
            n += 1
            info = tabs[t]
            out.append(f"#### `{t}`")
            out.append("")
            out.append(f"{TABLE_PURPOSE[t][1]}  *Created in {info['created']}.*")
            out.append("")
            out.append("| Column | Type |")
            out.append("|---|---|")
            for c, ty in info["cols"].items():
                out.append(f"| `{c}` | {ty} |")
            out.append("")
    if missing:
        print("WARNING: tables described but not found in migrations: " + ", ".join(missing), file=sys.stderr)
    # tables the migrations create for the module that no description covers
    known = set(TABLE_PURPOSE) | {x.split(" / ")[0] for x, _ in SHARED_TABLES}
    return "\n".join(out), n



# ---------------------------------------------------------------------------------------------------------------
# Test inventory
# ---------------------------------------------------------------------------------------------------------------
def test_inventory():
    java = []
    base = os.path.join(ROOT, "platform/src/test/java/za/co/handyflow/platform/accountant")
    for f in sorted(glob.glob(base + "/**/*.java", recursive=True)):
        t = read(f)
        n = len(re.findall(r"@(?:org\.junit\.jupiter\.api\.)?(?:Test|ParameterizedTest)\b", t))
        kind = "Mockito (needs Maven)" if "org.mockito" in t else "plain"
        java.append((os.path.basename(f)[:-5], n, kind))
    web = []
    wbase = os.path.join(ROOT, "handyflow-web/src/pages/accountant")
    for f in sorted(glob.glob(wbase + "/*.test.ts*")):
        t = read(f)
        n = len(re.findall(r"^\s*(?:it|test)\(", t, re.M))
        web.append((os.path.basename(f), n))
    out = ["#### Backend (`platform/src/test/java/.../accountant`)", "", "| Test class | Tests | Runs in |", "|---|---|---|"]
    for n, c, k in java:
        out.append(f"| `{n}` | {c} | {k} |")
    out.append(f"| **Total** | **{sum(c for _, c, _ in java)}** | {sum(1 for _, _, k in java if k == 'plain')} plain classes, {sum(1 for _, _, k in java if k != 'plain')} Mockito classes |")
    out += ["", "#### Frontend (`handyflow-web/src/pages/accountant`)", "", "| Test file | Tests |", "|---|---|"]
    for n, c in web:
        out.append(f"| `{n}` | {c} |")
    out.append(f"| **Total** | **{sum(c for _, c in web)}** |")
    return "\n".join(out), len(java), len(web)

def fill(path, key, text):
    s = read(path)
    pat = re.compile(r"(<!--GEN:" + key + r"-->)(.*?)(<!--/GEN:" + key + r"-->)", re.S)
    if not pat.search(s):
        print(f"ERROR: marker {key} not found in {path}", file=sys.stderr)
        sys.exit(2)
    return pat.sub(lambda m: m.group(1) + "\n" + text + "\n" + m.group(3), s)


def main():
    check = "--check" in sys.argv
    eps = endpoints()
    results = {}
    results[os.path.join(DOCS, "04-API-REFERENCE.md")] = write_api_reference(eps)
    cat, n_perm = permission_catalogue(eps)
    p5 = os.path.join(DOCS, "05-PERMISSIONS-AND-ACCESS.md")
    s5 = fill(p5, "PERMISSIONS", cat)
    results[p5] = s5
    dd, n_tab = data_dictionary()
    p3 = os.path.join(DOCS, "03-DATA-MODEL.md")
    s3 = fill(p3, "TABLES", dd)
    s3_shared = "\n".join(f"| `{a}` | {b} |" for a, b in SHARED_TABLES)
    pat = re.compile(r"(<!--GEN:SHARED-->)(.*?)(<!--/GEN:SHARED-->)", re.S)
    s3 = pat.sub(lambda m: m.group(1) + "\n| Table | Used for |\n|---|---|\n" + s3_shared + "\n" + m.group(3), s3)
    results[p3] = s3
    ti, nj, nw = test_inventory()
    p10 = os.path.join(DOCS, "10-TESTING.md")
    if os.path.exists(p10):
        results[p10] = fill(p10, "TESTS", ti)
    stale = []
    for p, text in results.items():
        cur = read(p) if os.path.exists(p) else ""
        if cur != text:
            stale.append(p)
            if not check:
                with open(p, "w", encoding="utf8") as f:
                    f.write(text)
    print(f"{len(eps)} endpoints, {n_perm} permissions, {n_tab} tables")
    if check and stale:
        print("OUT OF DATE: " + ", ".join(os.path.relpath(p, ROOT) for p in stale))
        sys.exit(1)
    print(("Up to date." if check else "Wrote: " + ", ".join(os.path.relpath(p, ROOT) for p in stale)) if stale or check else "No changes.")


if __name__ == "__main__":
    main()
