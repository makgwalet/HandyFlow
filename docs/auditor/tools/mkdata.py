import os
import re,glob,os
d=os.path.join(os.path.dirname(os.path.abspath(__file__)),'..','..','..','platform','src','main','resources','db','migration')+'/'
files=sorted([f for f in glob.glob(d+'V*.sql') if re.search(r'audit_practice|auditor_|external_audit|audit_firm|V241__|V412__|V413__|V414__|V407__',f)],key=lambda f:int(re.search(r'V(\d+)__',f).group(1)))
out=["# 12 — Data model (generated from the migrations)","",
"Generated on 2026-12-10 from `platform/src/main/resources/db/migration`. All firm tables start `ap_`. Every table holds `tenant_id`: for the firm side it is the **firm's** tenant, for the business side it is the **audited business's** tenant. Migrations are re-runnable (`IF NOT EXISTS`, `ON CONFLICT`), and Flyway is set to allow out-of-order versions.","",
"The \"Rules in the database\" column lists the messages raised by triggers in that migration. These are the guarantees that hold even if application code is wrong. Read them as the list of things that **cannot** be done.","",
"| Migration | Tables | Rules in the database (trigger messages) |","|---|---|---|"]
for f in files:
    s=open(f,encoding='utf-8').read()
    t=re.findall(r'CREATE TABLE (?:IF NOT EXISTS )?([a-z_]+)',s)
    msgs=re.findall(r"RAISE EXCEPTION '((?:[^']|'')*)'",s)
    msgs=[m.replace("''","'") for m in msgs]
    # dedupe keep order
    seen=[];[seen.append(m) for m in msgs if m not in seen]
    v=os.path.basename(f).split('__')[0]; name=os.path.basename(f).split('__')[1][:-4]
    if not t and not seen: continue
    out.append(f"| {v} `{name}` | {', '.join('`'+x+'`' for x in t) or '(alters existing tables)'} | {'; '.join(seen) if seen else '—'} |")
open(os.path.join(os.path.dirname(os.path.abspath(__file__)),'..','12-DATA-MODEL.md'),'w').write('\n'.join(out)+'\n')
print(len(out))
extra = r'''

## What the tables hold, by area

| Area | Tables | Notes |
|---|---|---|
| Firm | `ap_firms`, `ap_offices`, `ap_members` | One firm per tenant. A member is a platform user with a firm role (16 roles, see 14). |
| Clients | `ap_clients`, `ap_client_entities`, `ap_client_contacts`, `ap_client_profile` | A client has legal entities (company, trust, NPO, partnership, sole proprietor, other) and contacts. The profile holds the public-interest flag, reporting framework label, year-end, first-year flag and previous auditor. |
| Engagements | `ap_engagements`, `ap_engagement_acceptance`, `ap_engagement_team`, `ap_independence`, `ap_engagement_history`, `ap_engagement_profile`, `ap_engagement_letters`, `ap_engagement_budget`, `ap_time_entries` | Types AUDIT, REVIEW, AGREED_UPON_PROCEDURES, OTHER_ASSURANCE. Ten statuses (see 15). Team roles PARTNER, MANAGER, SUPERVISOR, SENIOR, ASSOCIATE, SPECIALIST, QUALITY_REVIEWER. |
| Planning | `ap_materiality`, `ap_risks`, `ap_risk_history`, `ap_engagement_programmes`, `ap_programme_steps`, `ap_account_map` | Materiality benchmarks REVENUE, PROFIT_BEFORE_TAX, TOTAL_ASSETS, EQUITY, TOTAL_EXPENSES, OTHER. Risk levels LOW, MEDIUM, HIGH. |
| Methodology | `ap_method_templates`, `ap_method_versions`, `ap_method_procedures` | Published versions are frozen. An engagement pins the version in force when it starts. |
| Evidence | `ap_pbc_items`, `ap_pbc_history`, `ap_evidence`, `ap_evidence_files` | PBC statuses REQUESTED, RECEIVED, ACCEPTED, RETURNED, NOT_AVAILABLE. Stored files have a version and a SHA-256 and are append-only. |
| Workpapers | `ap_workpapers`, `ap_review_notes`, `ap_tick_marks`, `ap_tieouts` | Workpaper statuses DRAFT, PREPARED, REVIEWED, LOCKED. |
| Testing | `ap_samples`, `ap_sample_items`, `ap_tb_snapshots`, `ap_tb_lines`, `ap_flux_settings`, `ap_flux_explanations`, `ap_journal_imports`, `ap_journal_lines`, `ap_fs_lines` | Samples are selections only, with no statistical claim. The trial balance is a snapshot, never a ledger. |
| Findings and reporting | `ap_misstatements`, `ap_misstatement_history`, `ap_representations`, `ap_check_items`, `ap_check_history`, `ap_eqr_points`, `ap_eqr_signoffs`, `ap_reports`, `ap_file_assembly`, `ap_file_assembly_history`, `ap_post_assembly_changes`, `ap_communications`, `ap_communication_points`, `ap_communication_point_events`, `ap_irregularities`, `ap_irregularity_history` | Report statuses DRAFT, APPROVED, ISSUED, SUPERSEDED. |
| Confirmations | `ap_confirmations`, `ap_confirmation_links`, `ap_confirmation_responses`, `ap_code_attempts` | Only a hash of the one-time link token is stored. |
| Firm quality | `ap_qm_risks`, `ap_qm_responses`, `ap_qm_checks`, `ap_qm_deficiencies`, `ap_qm_history`, `ap_transparency_reports` | The firm writes all wording. |
| Group and joint | `ap_group_components`, `ap_group_component_history`, `ap_joint_audits`, `ap_joint_firms`, `ap_joint_allocations`, `ap_joint_crossreviews`, `ap_joint_differences` | Records only; no consolidation. |
| Link to the client's own business | `ap_client_links`, `ap_client_link_events`, `ap_business_link_invites`, `ap_client_releases` | Consent based. A link shares nothing by itself. |
| Records of access and security | `ap_access_log`, `ap_alert_log`, `ap_security_incidents`, `ap_security_incident_events` | Append only. |
| Business side | `auditor_access_grants`, `audit_shares`, `external_audit_engagements`, `audit_evidence_requests` (+ rounds, round files, comments), `audit_queries` (+ messages), `audit_firm_requests` | Business tenant. A grant is one auditor's access to one business. |

## Rules that apply across the model

1. **Tenant first.** Every statement that touches a firm table names `tenant_id`. `AuditPracticeTenantScopeTest` fails the build if a listed service forgets. The cross-firm services are listed in 11 and are the only exceptions.
2. **Histories are append only.** Every `*_history`, `*_events`, the access log and the alert log refuse update and delete in the database.
3. **Signed, approved, issued or published rows do not change in place.** A change is a new version or a new row that supersedes the old one.
4. **Numbers.** Reference numbers per firm or business (`ER-0001`, `SI-0001`, `CONF-…`) are allocated in the service and protected by a unique constraint.
5. **No second ledger.** Trial balances, journals and statement lines are working copies for audit testing. Nothing posts to the accounting module.
'''
open(os.path.join(os.path.dirname(os.path.abspath(__file__)),'..','12-DATA-MODEL.md'),'a').write(extra)
