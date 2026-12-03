#!/usr/bin/env python3
"""
Regenerates the parts of the CRM documentation that come straight from the code, so they cannot drift:

  docs/crm/04-API-REFERENCE.md           every endpoint: method, path, permission, summary
  the <!--GEN:...--> blocks inside
    docs/crm/03-DATA-MODEL.md             table dictionary (columns from the Flyway migrations)
    docs/crm/05-PERMISSIONS-AND-ACCESS.md permission catalogue (name, area, sensitivity, meaning, endpoints)
    docs/crm/10-TESTING.md                test inventory (classes, number of tests, whether they need Maven)

Run from the repository root:   python3 docs/crm/tools/generate-reference.py
Add --check to fail (exit 1) when a generated file is out of date, for use in a review or CI step.

It only reads source files. It needs no database, no Maven and no network.
Column types come from CREATE TABLE and ALTER TABLE ... ADD COLUMN. A later ALTER COLUMN ... TYPE is not followed,
so read the migration itself when a type matters.
"""
import glob
import os
import re
import sys
from collections import OrderedDict, defaultdict

ROOT = os.getcwd()
API = os.path.join(ROOT, "platform/src/main/java/za/co/handyflow/platform/crm/api")
MIG = os.path.join(ROOT, "platform/src/main/resources/db/migration")
DOCS = os.path.join(ROOT, "docs/crm")
TABLE_RE = r"(crm_\w+|customers|contacts|customer_\w+)"
PERMISSION_RE = r"(?:CRM|CUSTOMER|POPIA)_[A-Z_]+"

# ---------------------------------------------------------------------------------------------------------------
# Hand-written meaning for each controller (the code has no one-line description of them) and for each table.
# If a controller or table is added and missing here, the generator prints a warning and still lists it.
# ---------------------------------------------------------------------------------------------------------------
CONTROLLER_TITLES = OrderedDict([
    ("CustomerController", "Customers and leads: list, create, edit, delete and restore, tags, owner, deal, pipeline stage, convert, bulk change, duplicates"),
    ("ContactController", "Contact people on a customer"),
    ("CustomerCommunicationController", "Communication log on a customer (calls, emails, meetings)"),
    ("CustomerFollowUpController", "Follow-ups on a customer"),
    ("CrmTaskController", "Task queue across all customers"),
    ("OpportunityController", "Opportunities (deals) and their summary"),
    ("OpportunityExportController", "Opportunity CSV export"),
    ("CompanyHierarchyController", "Company groups: parent and branch companies"),
    ("SegmentController", "Saved segments and their export"),
    ("CustomFieldController", "Custom fields defined by the account"),
    ("CustomerImportController", "CSV and Excel import of customers"),
    ("CustomerExportController", "CSV export of customers"),
    ("CustomerMergeController", "Merging two customers into one"),
    ("CustomerProfilePdfController", "Customer profile as a PDF"),
    ("CustomerConsentController", "POPIA consent records and retention review"),
    ("PopiaExportController", "POPIA data-subject export and erasure"),
    ("LeadCaptureController", "Public lead capture endpoint and the keys that authorise it"),
    ("LeadScoringController", "Lead scoring rules and scores"),
    ("LeadRoutingController", "Lead routing rules"),
    ("WorkflowController", "Automation workflows"),
    ("CampaignController", "Campaigns, members and journeys"),
    ("WebhookController", "Outgoing webhooks, delivery log and outbox"),
    ("CrmReportingController", "Funnel, source and forecast reports"),
    ("ReportScheduleController", "Scheduled report emails"),
    ("CrmTargetController", "Sales targets and progress"),
    ("CrmAuditController", "CRM audit log and its export"),
])

TABLE_PURPOSE = {
    "customers": ("Customers and leads", "One row per customer or lead. `customer_type` is LEAD or CUSTOMER; `pipeline_stage` applies to leads. Soft-deleted with `deleted_at`; `anonymised_at` marks a POPIA erasure. `custom_values` holds the account's custom fields; `parent_customer_id` is the company hierarchy."),
    "customer_tags": ("Customers and leads", "Tags on a customer, one row per customer and tag. Tags are lower case and free text per account."),
    "customer_activities": ("Customers and leads", "The customer timeline: created, edited, stage changed, owner changed, notes, linked bookings, quotes and invoices, marketing consent, retention review. `payload` holds the before and after detail."),
    "customer_duplicate_dismissals": ("Customers and leads", "Pairs of customers someone marked as not duplicates, so they stop appearing on the Duplicates screen (V458)."),
    "customer_import_jobs": ("Customers and leads", "One row per import: file name, status PENDING, PROCESSING, DONE or FAILED, counts and the per-row errors."),
    "contacts": ("People and follow-up", "People at a customer, with one primary contact. Soft-deleted."),
    "customer_communications": ("People and follow-up", "Manual and automatic communication log: call, email, meeting, WhatsApp, SMS, other; inbound or outbound."),
    "customer_followups": ("People and follow-up", "Follow-ups and tasks on a customer with due date, assignee, priority, outcome and the reminder and escalation flags."),
    "crm_opportunities": ("Sales", "Deals on a customer with stage, amount, expected close date, owner and lost reason. Soft-deleted; optimistic locking through `version`."),
    "crm_sales_targets": ("Sales", "A monthly sales target per owner (V461)."),
    "crm_campaigns": ("Campaigns", "Campaigns with a goal, dates and a status DRAFT, ACTIVE, PAUSED or COMPLETED (V474)."),
    "crm_campaign_members": ("Campaigns", "Customers added to a campaign, their status ADDED, CONTACTED, RESPONDED or CONVERTED and how many journey steps they have had."),
    "crm_journey_steps": ("Campaigns", "The steps of a campaign's journey: do this many days after the person was added."),
    "crm_journey_runs": ("Campaigns", "Log of each journey step run for a member, with its outcome."),
    "crm_segments": ("Segments and fields", "Saved segments: a name and a list of conditions stored as JSON (V463)."),
    "crm_custom_fields": ("Segments and fields", "Custom fields the account defined, with type, options and whether required (V462, V475)."),
    "crm_scoring_rules": ("Automation", "Lead scoring rules: a condition and points between -100 and 100 (V468)."),
    "crm_routing_rules": ("Automation", "Lead routing rules, tried in `position` order; assignees are handed leads in turn through `next_index` (V468)."),
    "crm_workflows": ("Automation", "Workflows: a trigger, an optional condition and one action (V469)."),
    "crm_workflow_runs": ("Automation", "Log of each time a workflow ran for a customer, with its outcome."),
    "crm_report_schedules": ("Reports", "Scheduled report emails: which report, weekly or monthly, and who receives it (V470)."),
    "crm_capture_keys": ("Integrations", "Lead capture keys. Only a SHA-256 hash and a 12 character prefix are stored, never the key (V472)."),
    "crm_webhooks": ("Integrations", "Outgoing webhooks: address, signing secret, chosen events, active flag, failure count and suspension (V473)."),
    "crm_webhook_deliveries": ("Integrations", "Log of each delivery attempt to a webhook, kept 30 days."),
    "crm_webhook_outbox": ("Integrations", "Messages waiting to be sent to webhooks: status PENDING, RETRY, DELIVERED or DEAD, attempts and next attempt (V1023)."),
    "customer_consent": ("Compliance", "POPIA consent records per customer: lawful basis, purposes, source, evidence, withdrawal, retention expiry and review (V95)."),
    "crm_audit_events": ("Compliance", "The CRM audit log: who did what to which record and when (V471)."),
}
TABLE_GROUP_ORDER = ["Customers and leads", "People and follow-up", "Sales", "Campaigns", "Segments and fields", "Automation", "Reports",
                     "Integrations", "Compliance"]

# Tables and views the CRM reads or writes but does not own.
SHARED_TABLES = [
    ("customer_360_summary (view)", "Read-only view that Customer 360 reads to show linked bookings, quotes and invoices (V93, V1016). The CRM may not depend on those modules in code, so it reads them through SQL."),
    ("quotes / invoices / bookings", "Read by the data-subject export and by the erasure and delete guards to count active bookings and unpaid invoices. The CRM never writes to them."),
    ("customer_receipts / customer_refunds", "Owned by Invoicing (V390, V391). They carry a `customer_id` but are not CRM tables."),
    ("permissions / roles / role_permissions", "Where the CRM's authorities are registered and granted. See [05](05-PERMISSIONS-AND-ACCESS.md)."),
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
        # A comment after an annotation (`@PreAuthorize(...)  // why`) would break the annotation block, so drop comments first.
        s = re.sub(r'(?m)^[ \t]*//[^\n]*$', '', s)
        s = re.sub(r'(?m)(\))[ \t]+//[^\n"]*$', r'\1', s)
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
        return "public (key and rate limit)"
    names = authorities(raw)
    return " or ".join(f"`{n}`" for n in names) if names else f"`{raw}`"


def anchor(title):
    a = title.lower()
    a = re.sub(r"[^a-z0-9 \-]", "", a)
    return a.replace(" ", "-")


def write_api_reference(eps):
    by = defaultdict(list)
    for e in eps:
        by[e["ctl"]].append(e)
    lines = []
    w = lines.append
    w("# CRM: API reference")
    w("")
    w("> **Generated** from the controllers by `docs/crm/tools/generate-reference.py`. Do not edit by hand: change the code, then run the script.")
    w("")
    w(f"{len(eps)} endpoints in {len(by)} controllers. Paths are shown in full. Every response is wrapped as `ApiResponse<T>` (`success`, `data`, `message`) "
      "except file downloads (CSV, PDF). Errors come back with an HTTP status and a message; some also carry a code "
      "(see [06-BUSINESS-RULES.md](06-BUSINESS-RULES.md#refusals-and-their-codes)).")
    w("")
    w("## How to read the permission column")
    w("")
    w("- A name in backticks means the caller needs that authority. `or` means any one of the listed authorities is enough.")
    w("- Every path under `/api/v1/crm/` is also behind the CRM module guard: an account without the CRM module is refused, whatever the permission. "
      "The one exception is the public lead capture endpoint, which has no logged-in account.")
    w("- A list of customers, and most customer actions, are limited by ownership only when the caller asks (`mine=true`). Holding `CUSTOMER_READ` shows every customer in the account.")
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
            w(f"| {e['verb']} | `{e['path'] or '/'}` | {auth_cell(e['raw'])} | {e['summary'].replace('|', '/') or '(no summary in code)'} |")
        w("")
    return "\n".join(lines) + "\n"


# ---------------------------------------------------------------------------------------------------------------
# Permissions
# ---------------------------------------------------------------------------------------------------------------
def permission_catalogue(eps):
    desc = {}
    meta = {}
    for f in sorted(glob.glob(MIG + "/V*.sql"), key=lambda p: int(re.match(r"V(\d+)", os.path.basename(p)).group(1))):
        s = read(f)
        for m in re.finditer(r"'(" + PERMISSION_RE + r")'\s*,\s*'((?:[^']|'')*)'", s):
            desc.setdefault(m.group(1), m.group(2).replace("''", "'"))
        for m in re.finditer(r"'(" + PERMISSION_RE + r")'[^;]{0,260}?'crm'\s*,\s*(?:NULL|'[a-z_]+')\s*,\s*'([A-Z_]+)'\s*,\s*'([A-Z]+)'", s, re.S):
            meta.setdefault(m.group(1), (m.group(2), m.group(3)))
    uses = defaultdict(int)
    for e in eps:
        for n in authorities(e["raw"]):
            uses[n] += 1
    names = sorted(set(meta) | {n for n in uses if re.fullmatch(PERMISSION_RE, n)})   # meta = registered for the crm module; this skips words that only look like permissions
    lines = ["| Permission | Action | Sensitivity | What it allows | Endpoints |", "|---|---|---|---|---|"]
    for n in names:
        verb, sens = meta.get(n, ("?", "?"))
        lines.append(f"| `{n}` | {verb.lower()} | {sens.lower()} | {desc.get(n, '(no description in the migrations)')} | {uses.get(n, 0)} |")
    return "\n".join(lines), len(names)


# ---------------------------------------------------------------------------------------------------------------
# Data dictionary
# ---------------------------------------------------------------------------------------------------------------
def parse_tables():
    tabs = OrderedDict()
    files = sorted(glob.glob(MIG + "/V*.sql"), key=lambda p: int(re.match(r"V(\d+)", os.path.basename(p)).group(1)))
    skip = {"REFERENCES", "ON", "PRIMARY", "UNIQUE", "CHECK", "FOREIGN", "CONSTRAINT", "EXCLUDE"}
    for f in files:
        base = os.path.basename(f)
        ver = base[:base.index("__")]
        s = read(f)
        for m in re.finditer(r"CREATE TABLE(?: IF NOT EXISTS)?\s+" + TABLE_RE + r"\s*\((.*?)\n\);", s, re.S | re.I):
            name = m.group(1).lower()
            cols = OrderedDict()
            for line in m.group(2).split("\n"):
                l = line.strip().rstrip(",")
                if not l or l.startswith("--"):
                    continue
                mm = re.match(r"(\w+)\s+([A-Za-z]+(?:\([\d, ]+\))?(?:\s+WITH(?:OUT)? TIME ZONE)?)", l)
                if mm and mm.group(1).upper() not in skip:
                    notnull = " NOT NULL" if re.search(r"\bNOT NULL\b", l, re.I) else ""
                    cols[mm.group(1)] = mm.group(2).upper() + notnull
            if name not in tabs:
                tabs[name] = dict(created=ver, cols=cols)
            else:
                tabs[name]["cols"].update(cols)
        for m in re.finditer(r"ALTER TABLE\s+(?:IF EXISTS\s+)?" + TABLE_RE + r"\s+ADD COLUMN(?: IF NOT EXISTS)?\s+(\w+)\s+([A-Za-z]+(?:\([\d, ]+\))?)", s, re.I):
            t = m.group(1).lower()
            if t in tabs:
                tabs[t]["cols"][m.group(2)] = m.group(3).upper() + f" (added {ver})"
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
    owned_elsewhere = {"customer_receipts", "customer_refunds"}
    undescribed = [t for t in tabs if t not in TABLE_PURPOSE and t not in owned_elsewhere]
    if undescribed:
        print("WARNING: tables in migrations with no description: " + ", ".join(undescribed), file=sys.stderr)
    return "\n".join(out), n


# ---------------------------------------------------------------------------------------------------------------
# Test inventory
# ---------------------------------------------------------------------------------------------------------------
def test_inventory():
    java = []
    base = os.path.join(ROOT, "platform/src/test/java/za/co/handyflow/platform/crm")
    for f in sorted(glob.glob(base + "/**/*.java", recursive=True)):
        t = read(f)
        n = len(re.findall(r"@(?:org\.junit\.jupiter\.api\.)?(?:Test|ParameterizedTest)\b", t))
        kind = "Mockito (needs Maven)" if "org.mockito" in t else "plain"
        java.append((os.path.basename(f)[:-5], n, kind))
    web = []
    wbase = os.path.join(ROOT, "handyflow-web/src/pages/customers")
    for f in sorted(glob.glob(wbase + "/*.test.ts*")):
        t = read(f)
        n = len(re.findall(r"^\s*(?:it|test)\(", t, re.M))
        web.append((os.path.basename(f), n))
    out = ["#### Backend (`platform/src/test/java/.../crm`)", "", "| Test class | Tests | Runs in |", "|---|---|---|"]
    for n, c, k in java:
        out.append(f"| `{n}` | {c} | {k} |")
    out.append(f"| **Total** | **{sum(c for _, c, _ in java)}** | {sum(1 for _, _, k in java if k == 'plain')} plain classes, {sum(1 for _, _, k in java if k != 'plain')} Mockito classes |")
    out += ["", "#### Frontend (`handyflow-web/src/pages/customers`)", "", "| Test file | Tests |", "|---|---|"]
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
    results[p5] = fill(p5, "PERMISSIONS", cat)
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
    print(f"{len(eps)} endpoints, {n_perm} permissions, {n_tab} tables, {nj} backend test classes, {nw} frontend test files")
    if check and stale:
        print("OUT OF DATE: " + ", ".join(os.path.relpath(p, ROOT) for p in stale))
        sys.exit(1)
    print(("Up to date." if check else "Wrote: " + ", ".join(os.path.relpath(p, ROOT) for p in stale)) if stale or check else "No changes.")


if __name__ == "__main__":
    main()
