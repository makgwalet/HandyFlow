#!/usr/bin/env python3
"""Regenerates 03-DATA-DICTIONARY.md and 04-API-REFERENCE.md from the code.

Run from the repository root:  python3 docs/recruitmentagency/tools/generate_reference_docs.py
It reads the controllers under platform/src/main/java/.../recruitmentagency/api and the Flyway migrations, and rewrites the two
files next to this folder. Do not edit those two files by hand.
"""
import re, glob, os, collections, sys

ROOT = os.getcwd()
API_DIR = os.path.join(ROOT, "platform/src/main/java/za/co/handyflow/platform/recruitmentagency/api")
MIG_DIR = os.path.join(ROOT, "platform/src/main/resources/db/migration")
OUT_DIR = os.path.join(ROOT, "docs/recruitmentagency")

API_HEAD = '# Recruitment Agency: API reference\n\nGenerated from the controllers on 3 December 2026 (154 endpoints in 25 controllers). Every response is wrapped as `{ success, message, data }`. All paths start with `/api/v1/recruitment-agency` unless shown in full. Every agency endpoint also checks that the tenant has the `recruitmentagency` module switched on (`FeatureGuard.requireModule`). "Admin always allowed" means `RECRUITMENTAGENCY_ADMIN` is accepted wherever another recruitment permission is.\n\nPermission names in the table are short for `RECRUITMENTAGENCY_<NAME>`: Read, Manage, Admin, Candidate read (`CANDIDATE_READ`), CV, Placement manage (`PLACEMENT_MANAGE`), Billing manage (`BILLING_MANAGE`), Audit. Portal endpoints need a portal login (`PORTAL_USER`) and an active grant for the client or candidate in the path.\n\nErrors: 400 (invalid input, IllegalArgument), 401, 403, 404 (not found, also used for "belongs to someone else"), 409 (state conflict, IllegalState), 429 (rate limited). Errors come as `{ success:false, message, code }`; the screens show `message`.\n\n'
DIC_HEAD = '# Recruitment Agency: data dictionary\n\nGenerated from the Flyway migrations (V221 to V1080) on 3 December 2026: 26 tables, `reca_` prefix, one `tenant_id` on every row. The column list is what the migrations create; Hibernate runs with `ddl-auto: validate`, so the entities must match it exactly. Applied migrations are never edited; a change is a new migration. Next free number: **V1081**.\n\nConventions: UUID primary keys; `created_at` / `updated_at` as `TIMESTAMPTZ`; money as `NUMERIC(14,2)`; optimistic locking through a `version` column on requisitions, candidates, placements and invoices; personal data is cleared (not the row) on erasure so history stays whole.\n\n## How the tables relate\n\n```\nagency_profiles (1 per tenant)            agency_clients ──< client_contacts\n                                                │        ──< client_interactions\n                                                │        ──< client_agreements\n                                                └──< requisitions ──< applications >── candidates ──< candidate_consents\n                                                          │                                  │──< candidate_messages\n                                                          │                                  │──< assessments\n                                                          │                                  │──< candidate_portal_grants\n                                                          │                                  └──< candidate_erasure_requests\n                                                          ├──< placements ──< placement_stage_history\n                                                          │        │──< client_feedback\n                                                          │        └── invoices ──< payments / credit_notes / refunds\n                                                          └──< interviews (candidate + requisition)\n        temp_assignments (candidate + client) ──< timesheets ── invoices (billed weeks)\n        portal_access_grants (client portal login ↔ client)      saved_searches      cv_access_log\n```\n\nNotes: a placement belongs to one candidate, one requisition and one client; an application can become a placement when it is submitted; a temp invoice is an ordinary `reca_invoices` row with no placement; feedback hangs off the placement (the candidate put forward to that client).\n\n## Tables\n\n'

DESC = {
'Controller': 'The original module controller (RecruitmentAgencyController): agency profile, clients, requisitions, candidates, placements, invoices, payments, guarantees',
'ApplicationController':'Applications: being considered for a role, screening, moving, submitting',
'AgreementFileController':'Signed copy of a client agreement',
'AssessmentController':'Assessments and checks on a candidate',
'CandidateAccessController':'Agency side of candidate portal invites and role visibility',
'CandidateDataController':'CV upload and erasure requests',
'CandidatePortalController':'Candidate portal (signed-in candidates)',
'CandidateProfileController':'Candidate profile',
'ClientPlacementsController':'Placements tab on the client page',
'ClientProfileController':'Client profile, contacts, activity log',
'ComplianceController':'Agreements, consent, submission settings',
'CreditNoteController':'Credit notes',
'CvReadController':'Read a CV and suggest details',
'FeedbackController':'Client feedback on a candidate (agency side)',
'InterviewController':'Interviews, results, invites, texts, message log',
'InterviewReplyController':'Public interview reply page (no login)',
'MatchingController':'Best matches for a role',
'PortalAuthController':'Client portal sign-up and sign-in',
'PortalDataController':'Client portal data: roles, candidates, timesheets, invoices, feedback',
'RefundController':'Refunds and replacement search',
'ReportController':'Dashboard, pipeline, roles, invoices, reports',
'RequisitionBriefController':'Role brief and advert check',
'SavedSearchController':'Saved candidate searches',
'TempController':'Temp staffing: assignments, timesheets, invoicing, payroll export',
'TimelineController':'Candidate history timeline',
}
NICE = {'RECRUITMENTAGENCY_READ':'Read','RECRUITMENTAGENCY_MANAGE':'Manage','RECRUITMENTAGENCY_ADMIN':'Admin','RECRUITMENTAGENCY_CANDIDATE_READ':'Candidate read','RECRUITMENTAGENCY_CV':'CV','RECRUITMENTAGENCY_PLACEMENT_MANAGE':'Placement manage','RECRUITMENTAGENCY_BILLING_MANAGE':'Billing manage','RECRUITMENTAGENCY_AUDIT':'Audit','PORTAL_USER':'Portal user (signed-in portal login)'}

def who(a):
    if a == '(none)': return '**Public** (no sign-in)'
    parts = [x.strip() for x in a.split(',')]
    parts = [x for x in parts if x != 'RECRUITMENTAGENCY_ADMIN']
    if not parts: return 'Admin'
    txt = ' or '.join(NICE.get(x, x) for x in parts)
    return txt + ' (Admin always allowed)' if all(x.startswith('RECRUIT') for x in parts) else txt

def endpoints():
    rows = []
    for f in sorted(glob.glob(os.path.join(API_DIR, '*.java'))):
        s = open(f).read()
        cname = os.path.basename(f)[:-5].replace('RecruitmentAgency', '')
        if cname == '': cname = 'Controller'
        head = s.split('public class')[0]
        cls_pre = re.search(r'@PreAuthorize\("([^"]*)"\)', head)
        base = re.search(r'@RequestMapping\("([^"]*)"\)', head)
        base = base.group(1) if base else ''
        consts = dict(re.findall(r'String (\w+)\s*=\s*"([^"]*)"', s))
        for m in re.finditer(r'((?:\s*@[A-Za-z]+(?:\((?:[^()]|\([^()]*\))*\))?\s*)+)public\s+[^{;]*?\b(\w+)\s*\(', s):
            ann, name = m.group(1), m.group(2)
            mm = re.search(r'@(Get|Post|Put|Patch|Delete)Mapping(?:\(\s*(?:value\s*=\s*)?"([^"]*)"[^)]*\))?', ann)
            if not mm: continue
            pre = re.search(r'@PreAuthorize\("((?:[^"\\]|\\.)*)"\)', ann)
            pc = re.search(r'@PreAuthorize\((\w+)\)', ann)
            auth = pre.group(1) if pre else (consts.get(pc.group(1), '(none)') if pc else (cls_pre.group(1) if cls_pre else '(none)'))
            auths = re.findall(r"'([A-Z_]+)'", auth) or [auth]
            rows.append((cname, mm.group(1).upper(), base + (mm.group(2) or ''), name, ', '.join(auths)))
    return rows

def api_doc():
    groups = collections.OrderedDict()
    for c, v, p, n, a in endpoints(): groups.setdefault(c, []).append((v, p, n, a))
    out = [API_HEAD.replace('154 endpoints in 25 controllers', '%d endpoints in %d controllers' % (sum(len(x) for x in groups.values()), len(groups))), '## Contents\n']
    for c in groups: out.append('- [%s](#%s) – %s' % (c, c.lower(), DESC.get(c, '')))
    out.append('')
    for c, eps in groups.items():
        out += ['## ' + c + '\n', DESC.get(c, '') + '\n', '| Method | Path | Handler | Who may call it |\n|---|---|---|---|']
        for v, p, n, a in eps:
            p2 = p.replace('/api/v1/recruitment-agency', '') or '/'
            if not p.startswith('/api/v1/recruitment-agency'): p2 = p
            out.append('| %s | `%s` | `%s` | %s |' % (v, p2, n, who(a)))
        out.append('')
    return '\n'.join(out)

def split_cols(body):
    parts = []; d = 0; cur = ''
    for ch in body:
        if ch == '(': d += 1
        if ch == ')': d -= 1
        if ch == ',' and d == 0: parts.append(cur); cur = ''
        else: cur += ch
    if cur.strip(): parts.append(cur)
    return [p.strip() for p in parts]

def dictionary():
    files = sorted([f for f in glob.glob(os.path.join(MIG_DIR, 'V*.sql')) if re.match(r'V\d+__', os.path.basename(f))],
                   key=lambda f: int(re.match(r'V(\d+)__', os.path.basename(f)).group(1)))
    tables = collections.OrderedDict()
    ver = lambda f: 'V' + re.match(r'V(\d+)__', os.path.basename(f)).group(1)
    for f in files:
        s = re.sub(r'--[^\n]*', '', open(f).read())
        for m in re.finditer(r'CREATE TABLE (?:IF NOT EXISTS )?(reca_\w+)\s*\((.*?)\n\s*\)\s*;', s, re.S | re.I):
            cols = tables.setdefault(m.group(1), collections.OrderedDict())
            for p in split_cols(m.group(2)):
                if re.match(r'(PRIMARY|UNIQUE|CONSTRAINT|FOREIGN|CHECK)\b', p, re.I): continue
                mm = re.match(r'(\w+)\s+(.*)', p, re.S)
                if mm: cols[mm.group(1)] = (' '.join(mm.group(2).split()), ver(f))
        for m in re.finditer(r'ALTER TABLE (?:IF EXISTS )?(reca_\w+)\s+(.*?);', s, re.S | re.I):
            cols = tables.setdefault(m.group(1), collections.OrderedDict())
            for part in split_cols(m.group(2)):
                a = re.match(r'ADD COLUMN (?:IF NOT EXISTS )?(\w+)\s+(.*)', part, re.S | re.I)
                if a: cols[a.group(1)] = (' '.join(a.group(2).split()), ver(f))
            for a in re.finditer(r'DROP COLUMN (?:IF EXISTS )?(\w+)', m.group(2), re.I): cols.pop(a.group(1), None)
    out = []
    for t, c in tables.items():
        out.append('### `%s`\n\n| Column | Type and rules | Added |\n|---|---|---|' % t)
        for k, (ty, v) in c.items(): out.append('| `%s` | %s | %s |' % (k, ty.replace('|', '\\|'), v))
        out.append('')
    head = DIC_HEAD.replace('26 tables, `reca_` prefix', '%d tables, `reca_` prefix' % len(tables))
    return head + '\n'.join(out)

if __name__ == '__main__':
    open(os.path.join(OUT_DIR, '04-API-REFERENCE.md'), 'w').write(api_doc())
    open(os.path.join(OUT_DIR, '03-DATA-DICTIONARY.md'), 'w').write(dictionary())
    print('written')
