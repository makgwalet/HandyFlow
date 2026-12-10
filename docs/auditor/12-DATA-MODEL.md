# 12 — Data model (generated from the migrations)

Generated on 2026-12-10 from `platform/src/main/resources/db/migration`. All firm tables start `ap_`. Every table holds `tenant_id`: for the firm side it is the **firm's** tenant, for the business side it is the **audited business's** tenant. Migrations are re-runnable (`IF NOT EXISTS`, `ON CONFLICT`), and Flyway is set to allow out-of-order versions.

The "Rules in the database" column lists the messages raised by triggers in that migration. These are the guarantees that hold even if application code is wrong. Read them as the list of things that **cannot** be done.

| Migration | Tables | Rules in the database (trigger messages) |
|---|---|---|
| V241 `create_auditor_access_grants` | `auditor_access_grants` | — |
| V407 `audit_external_scope_and_sharing` | `audit_shares` | — |
| V412 `external_audit_engagements` | `external_audit_engagements` | — |
| V413 `audit_evidence_requests` | `audit_evidence_requests`, `audit_evidence_request_rounds`, `audit_evidence_request_round_files`, `audit_evidence_request_comments` | — |
| V414 `audit_queries` | `audit_queries`, `audit_query_messages` | — |
| V1203 `audit_practice_foundation` | `ap_firms`, `ap_offices`, `ap_members`, `ap_clients`, `ap_client_entities`, `ap_client_contacts` | — |
| V1204 `audit_practice_engagements` | `ap_engagements`, `ap_engagement_acceptance`, `ap_engagement_team`, `ap_independence`, `ap_engagement_history` | The engagement history cannot be changed or deleted |
| V1205 `audit_practice_letters_time` | `ap_engagement_letters`, `ap_engagement_budget`, `ap_time_entries` | An issued engagement letter cannot be deleted; The text of an issued engagement letter cannot be changed; write a new version |
| V1207 `audit_practice_methodology` | `ap_method_templates`, `ap_method_versions`, `ap_method_procedures` | A published method version cannot be deleted; A published method version cannot be changed; start a new version; The procedures of a published method version cannot be changed; start a new version |
| V1208 `audit_practice_planning` | `ap_materiality`, `ap_risks`, `ap_risk_history` | A materiality version cannot be deleted; record a new version; A materiality version cannot be changed; record a new version; The risk history cannot be changed or deleted |
| V1209 `audit_practice_programme` | `ap_engagement_programmes`, `ap_programme_steps` | — |
| V1210 `audit_practice_account_map` | `ap_account_map` | — |
| V1211 `audit_practice_pbc_evidence` | `ap_pbc_items`, `ap_pbc_history`, `ap_evidence` | The request history cannot be changed or deleted |
| V1212 `audit_practice_workpapers` | `ap_workpapers`, `ap_review_notes` | A workpaper that has been signed off cannot be deleted; A locked workpaper cannot be changed; The content of a signed-off workpaper cannot be changed; return it to the preparer first; A review note cannot be deleted; A review note cannot be rewritten; raise a new one |
| V1213 `audit_practice_confirmations` | `ap_confirmations` | — |
| V1215 `audit_practice_samples` | `ap_samples`, `ap_sample_items` | A sample cannot be deleted; A completed sample cannot be changed; The items of a completed sample cannot be changed |
| V1217 `audit_practice_trial_balance` | `ap_tb_snapshots`, `ap_tb_lines` | A trial balance snapshot cannot be changed or deleted; import a new one |
| V1218 `audit_practice_flux` | `ap_flux_settings`, `ap_flux_explanations` | A flux explanation cannot be changed or deleted; add a new one |
| V1219 `audit_practice_journals` | `ap_journal_imports`, `ap_journal_lines` | A journal listing cannot be changed or deleted; import a new one |
| V1221 `audit_practice_misstatements` | `ap_misstatements`, `ap_misstatement_history` | The misstatement history cannot be changed or deleted; A misstatement cannot be deleted |
| V1222 `audit_practice_representations` | `ap_representations` | A representation letter that has been requested cannot be deleted; The text of a requested representation letter cannot be changed; write a new version; An answered representation letter cannot be changed |
| V1223 `audit_practice_checklists` | `ap_check_items`, `ap_check_history` | The checklist history cannot be changed or deleted; A checklist item cannot be deleted; mark it not needed with a note |
| V1224 `audit_practice_quality_review` | `ap_eqr_points`, `ap_eqr_signoffs` | A quality review point cannot be deleted; A quality review point cannot be rewritten; raise a new one; The quality review has been signed off; its points cannot change; The quality review has been signed off; no more points can be raised; A quality review sign-off cannot be changed or removed |
| V1225 `audit_practice_reports` | `ap_reports` | An approved or issued report cannot be deleted; An approved report cannot be changed; withdraw the approval or write a new version; An issued report cannot be changed |
| V1226 `audit_practice_file_assembly` | `ap_file_assembly`, `ap_file_assembly_history` | The file assembly record cannot be deleted; The file assembly record cannot be changed; The retention date can only be extended, not shortened; The file assembly history cannot be changed or deleted |
| V1227 `audit_practice_quality_management` | `ap_qm_risks`, `ap_qm_responses`, `ap_qm_checks`, `ap_qm_deficiencies`, `ap_qm_history` | This quality management record cannot be changed or deleted; A quality management risk, response or deficiency cannot be deleted; retire or close it; A closed deficiency cannot be changed; A deficiency description cannot be rewritten; raise a new one |
| V1228 `audit_practice_group_components` | `ap_group_components`, `ap_group_component_history` | A group component cannot be deleted; withdraw it with a reason; A withdrawn component cannot be changed; Once instructed, the instruction, scope and component cannot be changed; A recorded response cannot be changed; The group component history cannot be changed or deleted |
| V1229 `audit_practice_transparency` | `ap_transparency_reports` | An approved or published transparency report cannot be deleted; An approved transparency report cannot be changed; withdraw the approval or write a new version; A published transparency report cannot be changed |
| V1231 `audit_practice_tickmarks_tieouts` | `ap_tick_marks`, `ap_tieouts` | A tick mark cannot be deleted; switch it off instead; A tick mark's symbol and meaning cannot be changed; switch it off and add a new one; A tie-out on a locked workpaper cannot be changed |
| V1233 `audit_practice_client_links` | `ap_client_links`, `ap_client_link_events` | The link history cannot be changed or deleted; A client link cannot be deleted; The client, the code and who created the link cannot be changed; An ended link cannot be changed; The consent given for a link cannot be changed; end it and link again; A link cannot go back to pending |
| V1235 `audit_practice_statement_layout` | `ap_fs_lines` | — |
| V1239 `audit_practice_business_link_invites` | `ap_business_link_invites` | A link invite cannot be deleted; The code, the period, the note and who created the invite cannot be changed; An invite that has been used or cancelled cannot be changed |
| V1240 `audit_practice_client_releases` | `ap_client_releases` | A release cannot be deleted; A released document cannot be changed; release a new version instead; Receipt has already been acknowledged |
| V1241 `audit_firm_requests_bridge` | `audit_firm_requests` | A bridged request cannot be changed or deleted |
| V1242 `audit_practice_confirmation_links` | `ap_confirmation_links`, `ap_confirmation_responses` | A confirmation response cannot be deleted; A reviewed confirmation response cannot be changed; What the other party said cannot be changed |
| V1243 `audit_practice_code_attempts` | `ap_code_attempts` | — |
| V1244 `audit_practice_joint_audits` | `ap_joint_audits`, `ap_joint_firms`, `ap_joint_allocations`, `ap_joint_crossreviews`, `ap_joint_differences` | — |
| V1248 `audit_practice_client_engagement_profile` | `ap_client_profile`, `ap_engagement_profile` | — |
| V1249 `audit_practice_irregularities` | `ap_irregularities`, `ap_irregularity_history` | An irregularity record cannot be deleted; The details of an irregularity record cannot be changed; A recorded date or conclusion cannot be changed or cleared; The irregularity history cannot be changed or deleted |
| V1250 `audit_practice_communications` | `ap_communications`, `ap_communication_points`, `ap_communication_point_events` | An issued communication cannot be deleted; An issued communication cannot be changed; A point in an issued communication cannot be deleted; A point in an issued communication cannot be changed; A recorded response cannot be changed or deleted |
| V1251 `audit_practice_post_assembly_changes` | `ap_post_assembly_changes` | A post-assembly entry cannot be changed or deleted |
| V1252 `audit_practice_access_log` | `ap_access_log` | An access log entry cannot be changed or deleted |
| V1254 `audit_practice_evidence_files` | `ap_evidence_files` | A stored evidence file version cannot be changed or deleted |
| V1255 `audit_practice_alert_log` | `ap_alert_log` | — |
| V1256 `audit_practice_security_incidents` | `ap_security_incidents`, `ap_security_incident_events` | A security incident record cannot be deleted; The details of a security incident record cannot be changed; A recorded date or closing note cannot be changed or cleared; Once assessed, whether personal information was involved cannot be changed; A security incident cannot go back to an earlier status; The security incident history cannot be changed or deleted |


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
