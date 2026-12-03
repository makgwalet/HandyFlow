# Accountant: data model

Everything the Accountant module stores, how it is related, which rows can never change, and what to know before touching the schema.

The table dictionary in section 4 is **generated** from the Flyway migrations by `docs/accountant/tools/generate-reference.py`. The rest of this file is written by hand.

## 1. Rules that apply to every table

| Rule | Detail |
|---|---|
| Tenant isolation | Every Accountant table has a `tenant_id` (the practice). Every query filters on it. A practice never sees another practice's rows, including through the portal. |
| Hibernate does not change the schema | `spring.jpa.hibernate.ddl-auto` is `validate`. Only Flyway migrations change the schema. If an entity and a table disagree the app refuses to start. |
| Applied migrations are never edited | Flyway checksums them. A mistake is fixed by a new migration. Migrations are written to be re-runnable (`IF NOT EXISTS`, `ON CONFLICT DO NOTHING`). |
| Out-of-order migrations are on | Flyway reported `outOfOrder mode is active` when V1081 to V1094 applied on top of a database at V1080 (dev run, 2026-12-03), and warned the result "may not be reproducible". Check the setting for production, and apply migrations in version order wherever you can. |
| Soft delete over hard delete | Clients, workpaper files and similar rows are deactivated or flagged, not removed. See section 3 for the two places where hard deletion is actively blocked. |
| Money | `NUMERIC(15,2)`. Amounts are rounded half-up to the cent. VAT comes from `VatRateProvider`, not a literal. |
| Identity of people | Where a table stores a person who is not a user or a client (a director, a shareholder), it stores a **name only**. No ID number is kept in `acc_client_links` or `acc_fica_person_checks`. |

## 2. How the tables relate

```
accountant_profiles (practice)
        |
acc_clients ---- acc_client_groups        (group_id, V1085)
   |   \--------- acc_branches             (branch_id, V1091)
   |
   |-- acc_client_assignments              (staff <-> client; drives visibility)
   |-- acc_client_links                    (owner/director -> client; holder is a client or a name)
   |        \-- acc_fica_person_checks     (one PEP check per linked person)
   |-- acc_fica_profiles / acc_fica_profile_events
   |-- acc_fica_documents
   |-- acc_risk_assessments                (immutable; points at a rule set version)
   |-- acc_client_lifecycle / _events
   |-- acc_engagements / _events           (one per client per financial year)
   |-- acc_practice_letters                (engagement letters)
   |-- acc_service_schedules -> acc_service_runs
   |-- acc_time_entries --------+
   |-- acc_fee_notes -> acc_fee_note_lines   <-- billed time
   |        |-- acc_payments_received
   |        \-- acc_tax_documents -> acc_tax_document_lines   (a tax invoice is issued FROM a fee note;
   |                                                          a credit note is issued against a tax invoice)
   |-- acc_tax_deadlines
   |-- acc_document_requests
   |-- acc_workpaper_folders -> acc_workpaper_files -> acc_workpaper_audit
   |-- acc_periods / acc_period_events     (month open/locked)
   |-- acc_coa_accounts, prac_journals -> prac_journal_lines   (the client's own books)
   \-- acc_portal_access_grants            (portal user <-> client)

Practice-wide (no client): acc_tax_rule_sets/_events, acc_risk_rule_sets/_weights/_events, acc_risk_settings,
acc_fica_settings, acc_billing_settings, acc_attention_snapshots, acc_usage_snapshots,
acc_fee_note_sequences, acc_tax_document_sequences
```

## 3. Rows that cannot change, and why

| What | How it is enforced | Consequence |
|---|---|---|
| Issued tax invoices and credit notes (`acc_tax_documents`, `acc_tax_document_lines`) | Database trigger `trg_acc_tax_documents_immutable` and `trg_acc_tax_document_lines_immutable` refuse UPDATE and DELETE (V1089) | A mistake is corrected with a credit note, never an edit. |
| Recorded risk assessments (`acc_risk_assessments`) | Trigger `trg_acc_risk_assessments_immutable` refuses UPDATE and DELETE (V1094) | **A client that has a recorded assessment cannot be hard-deleted**, because the cascade would delete the assessment. Close or soft-delete the client instead. |
| Approved tax rule and risk rule sets | The service refuses to change an approved version; a change is a new version | Old assessments and old dates can always be explained against the rules in force at the time. |
| Event tables (`*_events`, `acc_workpaper_audit`) | Written by the application only; no endpoint edits or deletes them | They are the audit trail. Do not "clean them up". |
| Fee note and tax document numbers | Allocated from `acc_fee_note_sequences` and `acc_tax_document_sequences` inside the issuing transaction | A failed issue does not burn a number; numbers are never reused. |

On a first run you will see Flyway log "trigger ... does not exist, skipping". That is the migration's `DROP TRIGGER IF EXISTS` before it creates the trigger. It is expected.

## 3a. Naming history you will trip over

- Some client-books tables were renamed `prac_*` in **V59** (`acc_journals` to `prac_journals`, `acc_journal_lines` to `prac_journal_lines`, and others) to stop clashing with the Accounting engine's own `acc_journal_*` tables. **V62** recreated `prac_journal_lines`. **V158** recreated `acc_coa_accounts` and `acc_periods` because the rename had left the entities pointing at tables that did not exist. Today: client journals are `prac_journals` and `prac_journal_lines`; the client chart of accounts is `acc_coa_accounts`; client months are `acc_periods`.
- The Accounting engine owns `acc_journal_entries`, `acc_journal_lines` and the lock date. Two entities are deliberately named differently to avoid a Hibernate entity-name clash: `AccountantTimeEntry` (versus the projects module's `TimeEntry`) and `AccountantJournalLine` (versus the accounting module's `AccJournalLine`).

## 4. Table dictionary (generated)

Column types are read from the `CREATE TABLE` statements and later `ADD COLUMN` statements. Constraints, indexes and defaults are in the migrations; this is the field list.

<!--GEN:TABLES-->
### Practice profile

#### `accountant_profiles`

The practice's own details: name, practice number, VAT number, address, bank details, letterhead.  *Created in V58.*

| Column | Type |
|---|---|
| `id` | UUID |
| `tenant_id` | UUID NOT NULL |
| `firm_name` | VARCHAR(200) NOT NULL |
| `practice_number` | VARCHAR(50) |
| `registration_number` | VARCHAR(20) |
| `vat_number` | VARCHAR(15) |
| `contact_email` | VARCHAR(200) NOT NULL |
| `contact_phone` | VARCHAR(30) |
| `address` | JSONB |
| `vat_category` | VARCHAR(2) |
| `default_hourly_rate` | NUMERIC(10,2) NOT NULL |
| `year_end_month` | INTEGER NOT NULL |
| `created_at` | TIMESTAMP NOT NULL |
| `updated_at` | TIMESTAMP NOT NULL |
| `address_street` | VARCHAR(200) (added V283) |

### Clients

#### `acc_clients`

One row per client of the practice. Also carries `group_id` (V1085) and `branch_id` (V1091).  *Created in V58.*

| Column | Type |
|---|---|
| `id` | UUID |
| `tenant_id` | UUID NOT NULL |
| `entity_type` | VARCHAR(20) NOT NULL |
| `trading_name` | VARCHAR(200) NOT NULL |
| `registered_name` | VARCHAR(200) |
| `registration_number` | VARCHAR(30) |
| `tax_reference_number` | VARCHAR(15) |
| `vat_number` | VARCHAR(15) |
| `income_tax_number` | VARCHAR(15) |
| `vat_category` | VARCHAR(2) |
| `year_end_month` | INTEGER NOT NULL |
| `risk_rating` | VARCHAR(10) NOT NULL |
| `fica_completed` | BOOLEAN NOT NULL |
| `fica_completed_date` | DATE |
| `sars_agent_appointed` | BOOLEAN NOT NULL |
| `sars_agent_date` | DATE |
| `tcs_pin` | VARCHAR(20) |
| `tcs_pin_expiry` | DATE |
| `cipc_anniversary_date` | DATE |
| `cipc_last_return_date` | DATE |
| `onboarding_status` | VARCHAR(20) NOT NULL |
| `crm_customer_id` | UUID |
| `linked_tenant_id` | UUID |
| `contact_email` | VARCHAR(200) |
| `contact_phone` | VARCHAR(30) |
| `active` | BOOLEAN NOT NULL |
| `deleted_at` | TIMESTAMP |
| `created_at` | TIMESTAMP NOT NULL |
| `updated_at` | TIMESTAMP NOT NULL |
| `version` | BIGINT NOT NULL |
| `tcs_pin_reminder_30_sent` | BOOLEAN (added V155) |
| `client_deadline_reminders_enabled` | BOOLEAN (added V157) |
| `address_street` | VARCHAR(200) (added V283) |
| `group_id` | UUID (added V1085) |
| `branch_id` | UUID (added V1091) |

#### `acc_client_assignments`

Which staff member is assigned to which client. Drives who can see a client without `ACCOUNTANT_ALL_CLIENTS`.  *Created in V395.*

| Column | Type |
|---|---|
| `id` | UUID |
| `tenant_id` | UUID NOT NULL |
| `client_id` | UUID NOT NULL |
| `user_id` | UUID NOT NULL |
| `role` | VARCHAR(20) NOT NULL |
| `assigned_by` | UUID |
| `assigned_at` | TIMESTAMP NOT NULL |

#### `acc_client_groups`

A family, holding structure or person with their company and trust (V1085).  *Created in V1085.*

| Column | Type |
|---|---|
| `id` | UUID |
| `tenant_id` | UUID NOT NULL |
| `name` | VARCHAR(120) NOT NULL |
| `notes` | VARCHAR(500) |
| `created_by` | UUID |
| `created_at` | TIMESTAMPTZ NOT NULL |

#### `acc_client_links`

Ownership and director links: shareholder, director, trustee, beneficiary, member, partner (V1086). Names only, no ID numbers.  *Created in V1086.*

| Column | Type |
|---|---|
| `id` | UUID |
| `tenant_id` | UUID NOT NULL |
| `entity_client_id` | UUID NOT NULL |
| `holder_client_id` | UUID |
| `holder_name` | VARCHAR(200) |
| `kind` | VARCHAR(15) NOT NULL |
| `percent` | NUMERIC(5, 2) |
| `notes` | VARCHAR(300) |
| `created_by` | UUID |
| `created_at` | TIMESTAMPTZ NOT NULL |

#### `acc_branches`

Offices of the practice (V1091). Does not restrict visibility.  *Created in V1091.*

| Column | Type |
|---|---|
| `id` | UUID |
| `tenant_id` | UUID NOT NULL |
| `name` | VARCHAR(120) NOT NULL |
| `code` | VARCHAR(10) |
| `city` | VARCHAR(100) |
| `active` | BOOLEAN NOT NULL |
| `created_by` | UUID |
| `created_at` | TIMESTAMPTZ NOT NULL |

#### `acc_client_lifecycle`

Current lifecycle stage per client (V1090). No row means ACTIVE, or CLOSED if the client was already inactive.  *Created in V1090.*

| Column | Type |
|---|---|
| `client_id` | UUID |
| `tenant_id` | UUID NOT NULL |
| `stage` | VARCHAR(12) NOT NULL |
| `since` | TIMESTAMPTZ NOT NULL |
| `reason` | VARCHAR(500) |
| `changed_by` | UUID |

#### `acc_client_lifecycle_events`

Every lifecycle move: from, to, reason, who, when, override flag and what was outstanding (V1090).  *Created in V1090.*

| Column | Type |
|---|---|
| `id` | UUID |
| `tenant_id` | UUID NOT NULL |
| `client_id` | UUID NOT NULL |
| `from_stage` | VARCHAR(12) NOT NULL |
| `to_stage` | VARCHAR(12) NOT NULL |
| `reason` | VARCHAR(500) |
| `overridden` | BOOLEAN NOT NULL |
| `blockers` | VARCHAR(1000) |
| `changed_by` | UUID |
| `changed_at` | TIMESTAMPTZ NOT NULL |

### Engagement and review

#### `acc_engagements`

One row per client per financial year: OPEN, PREPARED, REVIEWED, SIGNED_OFF with preparer, reviewer and signer.  *Created in V395.*

| Column | Type |
|---|---|
| `id` | UUID |
| `tenant_id` | UUID NOT NULL |
| `client_id` | UUID NOT NULL |
| `financial_year` | INT NOT NULL |
| `status` | VARCHAR(20) NOT NULL |
| `prepared_by` | UUID |
| `prepared_at` | TIMESTAMP |
| `reviewed_by` | UUID |
| `reviewed_at` | TIMESTAMP |
| `signed_by` | UUID |
| `signed_at` | TIMESTAMP |
| `note` | VARCHAR(500) |
| `created_at` | TIMESTAMP NOT NULL |
| `updated_at` | TIMESTAMP NOT NULL |

#### `acc_engagement_events`

History of every engagement transition, including reopen reasons.  *Created in V395.*

| Column | Type |
|---|---|
| `id` | UUID |
| `tenant_id` | UUID NOT NULL |
| `engagement_id` | UUID NOT NULL |
| `action` | VARCHAR(20) NOT NULL |
| `by_user` | UUID |
| `note` | VARCHAR(500) |
| `at` | TIMESTAMP NOT NULL |

#### `acc_practice_letters`

Engagement letters and other practice letters, with their acceptance state.  *Created in V401.*

| Column | Type |
|---|---|
| `id` | UUID |
| `tenant_id` | UUID NOT NULL |
| `client_id` | UUID NOT NULL |
| `version` | INT NOT NULL |
| `title` | VARCHAR(150) NOT NULL |
| `scope` | TEXT NOT NULL |
| `exclusions` | TEXT |
| `fee_basis` | VARCHAR(10) NOT NULL |
| `fee_amount` | NUMERIC(15,2) |
| `fee_notes` | TEXT |
| `start_date` | DATE NOT NULL |
| `end_date` | DATE |
| `status` | VARCHAR(12) NOT NULL |
| `body_text` | TEXT |
| `created_by` | UUID |
| `created_at` | TIMESTAMPTZ NOT NULL |
| `sent_by` | UUID |
| `sent_at` | TIMESTAMPTZ |
| `accepted_by_name` | VARCHAR(150) |
| `accepted_method` | VARCHAR(12) |
| `accepted_on` | DATE |
| `accepted_recorded_by` | UUID |
| `decline_reason` | VARCHAR(500) |
| `ended_at` | TIMESTAMPTZ |

### Recurring work

#### `acc_service_schedules`

Recurring services (bookkeeping, VAT returns, payroll and so on) with frequency and fee.  *Created in V401.*

| Column | Type |
|---|---|
| `id` | UUID |
| `tenant_id` | UUID NOT NULL |
| `client_id` | UUID NOT NULL |
| `service_type` | VARCHAR(40) NOT NULL |
| `description` | VARCHAR(300) |
| `frequency` | VARCHAR(10) NOT NULL |
| `first_date` | DATE NOT NULL |
| `end_date` | DATE |
| `fee_amount` | NUMERIC(15,2) |
| `include_vat` | BOOLEAN NOT NULL |
| `due_days` | INT NOT NULL |
| `budget_hours` | NUMERIC(6,2) |
| `owner_user_id` | UUID |
| `letter_id` | UUID |
| `status` | VARCHAR(8) NOT NULL |
| `created_by` | UUID |
| `created_at` | TIMESTAMPTZ NOT NULL |

#### `acc_service_runs`

Each due occurrence of a schedule. Bills nothing by itself; billing is a separate, permissioned step.  *Created in V401.*

| Column | Type |
|---|---|
| `id` | UUID |
| `tenant_id` | UUID NOT NULL |
| `schedule_id` | UUID NOT NULL |
| `client_id` | UUID NOT NULL |
| `run_index` | INT NOT NULL |
| `run_date` | DATE NOT NULL |
| `status` | VARCHAR(8) NOT NULL |
| `fee_note_id` | UUID |
| `handled_by` | UUID |
| `handled_at` | TIMESTAMPTZ |
| `note` | VARCHAR(500) |
| `created_at` | TIMESTAMPTZ NOT NULL |

### Time and billing

#### `acc_time_entries`

Staff time per client, billable or not, with the status BILLED once put on a fee note.  *Created in V58.*

| Column | Type |
|---|---|
| `id` | UUID |
| `tenant_id` | UUID NOT NULL |
| `client_id` | UUID NOT NULL |
| `practitioner_id` | UUID |
| `entry_date` | DATE NOT NULL |
| `activity_type` | VARCHAR(50) NOT NULL |
| `description` | TEXT |
| `hours` | NUMERIC(5,2) NOT NULL |
| `hourly_rate` | NUMERIC(10,2) NOT NULL |
| `billable` | BOOLEAN NOT NULL |
| `status` | VARCHAR(15) NOT NULL |
| `invoice_id` | UUID |
| `created_at` | TIMESTAMP NOT NULL |
| `updated_at` | TIMESTAMP NOT NULL |
| `practitioner_name` | VARCHAR(255) (added V162) |

#### `acc_fee_notes`

Fee notes (the practice's billing document). Statuses DRAFT, SENT, PARTIAL, PAID, OVERDUE, WRITTEN_OFF.  *Created in V58.*

| Column | Type |
|---|---|
| `id` | UUID |
| `tenant_id` | UUID NOT NULL |
| `client_id` | UUID NOT NULL |
| `invoice_number` | VARCHAR(30) NOT NULL |
| `invoice_date` | DATE NOT NULL |
| `due_date` | DATE NOT NULL |
| `subtotal` | NUMERIC(15,2) NOT NULL |
| `vat_amount` | NUMERIC(15,2) NOT NULL |
| `total` | NUMERIC(15,2) NOT NULL |
| `status` | VARCHAR(15) NOT NULL |
| `recurring` | BOOLEAN NOT NULL |
| `recurrence_day` | INTEGER |
| `fixed_fee` | NUMERIC(15,2) |
| `notes` | TEXT |
| `sent_at` | TIMESTAMP |
| `paid_at` | TIMESTAMP |
| `created_at` | TIMESTAMP NOT NULL |
| `updated_at` | TIMESTAMP NOT NULL |

#### `acc_fee_note_lines`

Lines on a fee note.  *Created in V58.*

| Column | Type |
|---|---|
| `id` | UUID |
| `fee_note_id` | UUID NOT NULL |
| `description` | VARCHAR(500) NOT NULL |
| `quantity` | NUMERIC(8,2) NOT NULL |
| `unit_price` | NUMERIC(10,2) NOT NULL |
| `vat_rate` | NUMERIC(5,2) NOT NULL |
| `amount` | NUMERIC(15,2) NOT NULL |
| `time_entry_id` | UUID |
| `line_order` | INTEGER NOT NULL |

#### `acc_fee_note_sequences`

Atomic counter behind FN-YYYY-NNNNN numbers.  *Created in V270.*

| Column | Type |
|---|---|
| `tenant_id` | UUID NOT NULL |
| `year` | INT NOT NULL |
| `last_seq` | BIGINT NOT NULL |

#### `acc_payments_received`

Payments recorded against a fee note.  *Created in V58.*

| Column | Type |
|---|---|
| `id` | UUID |
| `tenant_id` | UUID NOT NULL |
| `client_id` | UUID NOT NULL |
| `fee_note_id` | UUID NOT NULL |
| `amount` | NUMERIC(15,2) NOT NULL |
| `payment_date` | DATE NOT NULL |
| `payment_method` | VARCHAR(30) |
| `reference` | VARCHAR(100) |
| `created_at` | TIMESTAMP NOT NULL |
| `notes` | TEXT (added V154) |

#### `acc_billing_settings`

Per-practice billing flags, including the VAT registration confirmation and the tax invoice switch (V1089).  *Created in V1089.*

| Column | Type |
|---|---|
| `tenant_id` | UUID |
| `vat_registered` | BOOLEAN NOT NULL |
| `tax_invoices_enabled` | BOOLEAN NOT NULL |
| `confirmation_note` | VARCHAR(500) |
| `confirmed_by` | UUID |
| `confirmed_at` | TIMESTAMPTZ |

### Compliance

#### `acc_tax_deadlines`

Tax and statutory deadlines per client (VAT201, EMP201, EMP501, ITR14, ITR12, IRP6, CIPC) with reminder flags.  *Created in V58.*

| Column | Type |
|---|---|
| `id` | UUID |
| `tenant_id` | UUID NOT NULL |
| `client_id` | UUID NOT NULL |
| `deadline_type` | VARCHAR(20) NOT NULL |
| `period_year` | INTEGER NOT NULL |
| `period_month` | INTEGER |
| `statutory_due_date` | DATE NOT NULL |
| `adjusted_due_date` | DATE NOT NULL |
| `status` | VARCHAR(10) NOT NULL |
| `filed_date` | DATE |
| `sars_reference` | VARCHAR(50) |
| `filing_amount` | NUMERIC(15,2) |
| `penalty_amount` | NUMERIC(15,2) |
| `notes` | TEXT |
| `reminder_30_sent` | BOOLEAN NOT NULL |
| `reminder_7_sent` | BOOLEAN NOT NULL |
| `reminder_1_sent` | BOOLEAN NOT NULL |
| `overdue_flagged_at` | TIMESTAMP |
| `created_at` | TIMESTAMP NOT NULL |
| `updated_at` | TIMESTAMP NOT NULL |

#### `acc_document_requests`

Requests to a client for documents or information, with due date and completion.  *Created in V58.*

| Column | Type |
|---|---|
| `id` | UUID |
| `tenant_id` | UUID NOT NULL |
| `client_id` | UUID NOT NULL |
| `folder_id` | UUID |
| `requested_by` | UUID |
| `description` | TEXT NOT NULL |
| `items` | JSONB NOT NULL |
| `status` | VARCHAR(15) NOT NULL |
| `due_date` | DATE |
| `completed_at` | TIMESTAMP |
| `created_at` | TIMESTAMP NOT NULL |
| `updated_at` | TIMESTAMP NOT NULL |

### FICA

#### `acc_fica_documents`

Identity and verification documents per client, with verified status and expiry.  *Created in V58.*

| Column | Type |
|---|---|
| `id` | UUID |
| `tenant_id` | UUID NOT NULL |
| `client_id` | UUID NOT NULL |
| `doc_type` | VARCHAR(30) NOT NULL |
| `file_name` | VARCHAR(300) |
| `storage_key` | VARCHAR(500) |
| `verified` | BOOLEAN NOT NULL |
| `verified_by` | UUID |
| `verified_at` | TIMESTAMP |
| `expiry_date` | DATE |
| `created_at` | TIMESTAMP NOT NULL |
| `file_content_base64` | TEXT (added V156) |
| `reminder_30_sent` | BOOLEAN (added V159) |
| `uploaded_by_type` | VARCHAR(15) (added V161) |

#### `acc_fica_profiles`

Structured FICA risk profile per client (V1093).  *Created in V1093.*

| Column | Type |
|---|---|
| `client_id` | UUID |
| `tenant_id` | UUID NOT NULL |
| `business_type` | VARCHAR(120) |
| `country_code` | CHAR(2) |
| `relationship_purpose` | VARCHAR(300) |
| `source_of_funds` | VARCHAR(300) |
| `owners_confirmed` | BOOLEAN NOT NULL |
| `screening_note` | VARCHAR(500) |
| `reviewed_by` | UUID |
| `reviewed_at` | TIMESTAMPTZ |
| `next_review_due` | DATE |
| `updated_by` | UUID |
| `updated_at` | TIMESTAMPTZ NOT NULL |

#### `acc_fica_person_checks`

PEP check per person linked to a client (V1093).  *Created in V1093.*

| Column | Type |
|---|---|
| `link_id` | UUID |
| `tenant_id` | UUID NOT NULL |
| `client_id` | UUID NOT NULL |
| `pep_status` | VARCHAR(20) NOT NULL |
| `check_method` | VARCHAR(20) |
| `checked_on` | DATE |
| `note` | VARCHAR(500) |
| `checked_by` | UUID |
| `updated_at` | TIMESTAMPTZ NOT NULL |

#### `acc_fica_profile_events`

Append-only history of every profile save, check and review (V1093).  *Created in V1093.*

| Column | Type |
|---|---|
| `id` | UUID |
| `tenant_id` | UUID NOT NULL |
| `client_id` | UUID NOT NULL |
| `link_id` | UUID |
| `action` | VARCHAR(20) NOT NULL |
| `detail` | VARCHAR(600) NOT NULL |
| `actor_id` | UUID |
| `at` | TIMESTAMPTZ NOT NULL |

#### `acc_fica_settings`

Whether the practice has confirmed it is an accountable institution (V1093).  *Created in V1093.*

| Column | Type |
|---|---|
| `tenant_id` | UUID |
| `accountable_institution` | BOOLEAN |
| `confirmed_by` | UUID |
| `confirmed_at` | TIMESTAMPTZ |
| `note` | VARCHAR(500) |

### Risk rules

#### `acc_risk_rule_sets`

Numbered versions of the client-risk rules with life cycle and effective date (V1094).  *Created in V1094.*

| Column | Type |
|---|---|
| `id` | UUID |
| `tenant_id` | UUID NOT NULL |
| `version` | INTEGER NOT NULL |
| `status` | VARCHAR(12) NOT NULL |
| `effective_from` | DATE NOT NULL |
| `summary` | VARCHAR(300) NOT NULL |
| `medium_from` | INTEGER NOT NULL |
| `high_from` | INTEGER NOT NULL |
| `high_risk_countries` | VARCHAR(600) NOT NULL |
| `created_by` | UUID |
| `created_at` | TIMESTAMPTZ NOT NULL |
| `submitted_at` | TIMESTAMPTZ |
| `officer_name` | VARCHAR(150) |
| `approved_on` | DATE |
| `decided_by` | UUID |
| `decided_at` | TIMESTAMPTZ |
| `reject_reason` | VARCHAR(500) |

#### `acc_risk_rule_weights`

Points per factor for each rule set, the Medium and High thresholds and the country list (V1094).  *Created in V1094.*

| Column | Type |
|---|---|
| `rule_set_id` | UUID NOT NULL |
| `factor_key` | VARCHAR(40) NOT NULL |
| `points` | INTEGER NOT NULL |

#### `acc_risk_rule_events`

Who proposed, submitted, approved or rejected each rule set, and when (V1094).  *Created in V1094.*

| Column | Type |
|---|---|
| `id` | UUID |
| `tenant_id` | UUID NOT NULL |
| `rule_set_id` | UUID NOT NULL |
| `action` | VARCHAR(12) NOT NULL |
| `note` | VARCHAR(500) |
| `acted_by` | UUID |
| `acted_at` | TIMESTAMPTZ NOT NULL |

#### `acc_risk_settings`

The named compliance officer for the practice (V1094).  *Created in V1094.*

| Column | Type |
|---|---|
| `tenant_id` | UUID |
| `officer_name` | VARCHAR(150) |
| `officer_user_id` | UUID |
| `appointment_ref` | VARCHAR(200) |
| `named_by` | UUID |
| `named_at` | TIMESTAMPTZ |

#### `acc_risk_assessments`

Recorded risk assessments. Immutable: a trigger refuses update and delete (V1094).  *Created in V1094.*

| Column | Type |
|---|---|
| `id` | UUID |
| `tenant_id` | UUID NOT NULL |
| `client_id` | UUID NOT NULL |
| `score` | INTEGER NOT NULL |
| `suggested` | VARCHAR(10) NOT NULL |
| `rating_then` | VARCHAR(10) |
| `rule_version` | INTEGER |
| `rules_approved` | BOOLEAN NOT NULL |
| `factors` | TEXT NOT NULL |
| `recorded_by` | UUID |
| `recorded_at` | TIMESTAMPTZ NOT NULL |

### Tax rules and invoices

#### `acc_tax_rule_sets`

Versioned tax rule sets, kinds DEADLINES and VAT_INVOICE, with approval details (V1088).  *Created in V1088.*

| Column | Type |
|---|---|
| `id` | UUID |
| `tenant_id` | UUID NOT NULL |
| `rule_key` | VARCHAR(30) NOT NULL |
| `version` | INTEGER NOT NULL |
| `status` | VARCHAR(12) NOT NULL |
| `effective_from` | DATE NOT NULL |
| `summary` | VARCHAR(300) NOT NULL |
| `content` | TEXT NOT NULL |
| `created_by` | UUID |
| `created_at` | TIMESTAMPTZ NOT NULL |
| `submitted_at` | TIMESTAMPTZ |
| `reviewer_name` | VARCHAR(150) |
| `reviewer_registration` | VARCHAR(80) |
| `legislative_reference` | VARCHAR(300) |
| `approved_on` | DATE |
| `decided_by` | UUID |
| `decided_at` | TIMESTAMPTZ |
| `reject_reason` | VARCHAR(500) |

#### `acc_tax_rule_events`

Event trail for tax rule sets (V1088).  *Created in V1088.*

| Column | Type |
|---|---|
| `id` | UUID |
| `tenant_id` | UUID NOT NULL |
| `rule_set_id` | UUID NOT NULL |
| `action` | VARCHAR(12) NOT NULL |
| `note` | VARCHAR(500) |
| `acted_by` | UUID |
| `acted_at` | TIMESTAMPTZ NOT NULL |

#### `acc_tax_documents`

Issued tax invoices and credit notes. Immutable once issued (V1089).  *Created in V1089.*

| Column | Type |
|---|---|
| `id` | UUID |
| `tenant_id` | UUID NOT NULL |
| `client_id` | UUID NOT NULL |
| `doc_type` | VARCHAR(12) NOT NULL |
| `doc_number` | VARCHAR(20) NOT NULL |
| `issue_date` | DATE NOT NULL |
| `fee_note_id` | UUID |
| `original_document_id` | UUID |
| `supplier_name` | VARCHAR(200) NOT NULL |
| `supplier_vat_number` | VARCHAR(15) NOT NULL |
| `supplier_address` | VARCHAR(400) NOT NULL |
| `recipient_name` | VARCHAR(200) NOT NULL |
| `recipient_vat_number` | VARCHAR(15) |
| `recipient_address` | VARCHAR(400) NOT NULL |
| `subtotal` | NUMERIC(15, 2) NOT NULL |
| `vat_amount` | NUMERIC(15, 2) NOT NULL |
| `total` | NUMERIC(15, 2) NOT NULL |
| `reason` | VARCHAR(500) |
| `ledger_effect` | VARCHAR(12) NOT NULL |
| `issued_by` | UUID |
| `issued_at` | TIMESTAMPTZ NOT NULL |

#### `acc_tax_document_lines`

Lines of issued tax documents. Immutable (V1089).  *Created in V1089.*

| Column | Type |
|---|---|
| `id` | UUID |
| `document_id` | UUID NOT NULL |
| `line_order` | INTEGER NOT NULL |
| `description` | VARCHAR(500) NOT NULL |
| `quantity` | NUMERIC(10, 2) NOT NULL |
| `unit_price` | NUMERIC(12, 2) NOT NULL |
| `vat_rate` | NUMERIC(5, 2) NOT NULL |
| `amount` | NUMERIC(15, 2) NOT NULL |

#### `acc_tax_document_sequences`

Counter behind TI-000001 and CN-000001 numbering (V1089).  *Created in V1089.*

| Column | Type |
|---|---|
| `tenant_id` | UUID NOT NULL |
| `doc_type` | VARCHAR(12) NOT NULL |
| `last_seq` | INTEGER NOT NULL |

### Books of the client

#### `acc_periods`

Month status (OPEN or LOCKED) per client.  *Created in V58.*

| Column | Type |
|---|---|
| `id` | UUID |
| `tenant_id` | UUID NOT NULL |
| `client_id` | UUID NOT NULL |
| `period_year` | INTEGER NOT NULL |
| `period_month` | INTEGER NOT NULL |
| `status` | VARCHAR(15) NOT NULL |
| `closed_at` | TIMESTAMP |
| `closed_by` | UUID |
| `created_at` | TIMESTAMP NOT NULL |

#### `acc_period_events`

Every close and reopen of a client month, with reason (V1084).  *Created in V1084.*

| Column | Type |
|---|---|
| `id` | UUID |
| `tenant_id` | UUID NOT NULL |
| `client_id` | UUID NOT NULL |
| `period_year` | INTEGER NOT NULL |
| `period_month` | INTEGER NOT NULL |
| `action` | VARCHAR(10) NOT NULL |
| `reason` | VARCHAR(500) |
| `acted_by` | UUID |
| `acted_at` | TIMESTAMPTZ NOT NULL |

#### `acc_coa_accounts`

The client's own chart of accounts.  *Created in V58.*

| Column | Type |
|---|---|
| `id` | UUID |
| `tenant_id` | UUID NOT NULL |
| `client_id` | UUID NOT NULL |
| `account_code` | VARCHAR(20) NOT NULL |
| `account_name` | VARCHAR(200) NOT NULL |
| `account_type` | VARCHAR(20) NOT NULL |
| `sub_type` | VARCHAR(50) |
| `vat_applicable` | BOOLEAN NOT NULL |
| `vat_type` | VARCHAR(10) |
| `tax_schedule` | VARCHAR(30) |
| `parent_id` | UUID |
| `active` | BOOLEAN NOT NULL |
| `created_at` | TIMESTAMP NOT NULL |

#### `prac_journals`

Journals prepared for a client's books. Renamed from acc_journals in V59.  *Created in V58, renamed V59.*

| Column | Type |
|---|---|
| `id` | UUID |
| `tenant_id` | UUID NOT NULL |
| `client_id` | UUID NOT NULL |
| `period_id` | UUID NOT NULL |
| `reference` | VARCHAR(50) NOT NULL |
| `description` | TEXT NOT NULL |
| `journal_type` | VARCHAR(20) NOT NULL |
| `status` | VARCHAR(15) NOT NULL |
| `prepared_by` | UUID |
| `prepared_at` | TIMESTAMP |
| `reviewed_by` | UUID |
| `reviewed_at` | TIMESTAMP |
| `approved_by` | UUID |
| `approved_at` | TIMESTAMP |
| `posted_at` | TIMESTAMP |
| `reversed_by_journal_id` | UUID |
| `journal_date` | DATE NOT NULL |
| `created_at` | TIMESTAMP NOT NULL |
| `updated_at` | TIMESTAMP NOT NULL |
| `version` | BIGINT NOT NULL |

#### `prac_journal_lines`

Lines of those journals. Recreated in V62.  *Created in V20, renamed V59.*

| Column | Type |
|---|---|
| `id` | UUID |
| `tenant_id` | UUID NOT NULL |
| `journal_entry_id` | UUID NOT NULL |
| `account_id` | UUID NOT NULL |
| `description` | VARCHAR(500) |
| `debit_amount` | NUMERIC(15,2) NOT NULL |
| `credit_amount` | NUMERIC(15,2) NOT NULL |
| `sort_order` | INT NOT NULL |
| `created_at` | TIMESTAMP NOT NULL |
| `journal_id` | UUID NOT NULL |
| `debit` | NUMERIC(15,2) NOT NULL |
| `credit` | NUMERIC(15,2) NOT NULL |
| `vat_amount` | NUMERIC(15,2) |
| `vat_type` | VARCHAR(10) |
| `line_order` | INTEGER NOT NULL |
| `entry_id` | UUID NOT NULL |
| `cost_centre_id` | UUID (added V403) |

### Workpapers

#### `acc_workpaper_folders`

Folder tree per client and year.  *Created in V58.*

| Column | Type |
|---|---|
| `id` | UUID |
| `tenant_id` | UUID NOT NULL |
| `client_id` | UUID NOT NULL |
| `parent_id` | UUID |
| `engagement_year` | INTEGER NOT NULL |
| `name` | VARCHAR(200) NOT NULL |
| `folder_type` | VARCHAR(20) |
| `sort_order` | INTEGER NOT NULL |
| `created_at` | TIMESTAMP NOT NULL |

#### `acc_workpaper_files`

Versioned workpaper files with review status. Soft-deleted, never removed.  *Created in V58.*

| Column | Type |
|---|---|
| `id` | UUID |
| `tenant_id` | UUID NOT NULL |
| `client_id` | UUID NOT NULL |
| `folder_id` | UUID NOT NULL |
| `file_name` | VARCHAR(300) NOT NULL |
| `storage_key` | VARCHAR(500) |
| `mime_type` | VARCHAR(100) |
| `file_size_bytes` | BIGINT |
| `review_status` | VARCHAR(20) NOT NULL |
| `prepared_by` | UUID |
| `prepared_at` | TIMESTAMP |
| `reviewed_by` | UUID |
| `reviewed_at` | TIMESTAMP |
| `signed_off_by` | UUID |
| `signed_off_at` | TIMESTAMP |
| `version_number` | INTEGER NOT NULL |
| `superseded_by` | UUID |
| `created_at` | TIMESTAMP NOT NULL |
| `updated_at` | TIMESTAMP NOT NULL |
| `file_content_base64` | TEXT (added V163) |

#### `acc_workpaper_audit`

Audit log of every workpaper action; `note` added in V1081.  *Created in V58.*

| Column | Type |
|---|---|
| `id` | UUID |
| `tenant_id` | UUID NOT NULL |
| `file_id` | UUID NOT NULL |
| `event_type` | VARCHAR(20) NOT NULL |
| `performed_by` | UUID |
| `performed_at` | TIMESTAMP NOT NULL |
| `metadata` | JSONB |
| `note` | VARCHAR(500) (added V1081) |

### Client portal

#### `acc_portal_access_grants`

Which portal user may see which client.  *Created in V160.*

| Column | Type |
|---|---|
| `id` | UUID |
| `tenant_id` | UUID NOT NULL |
| `portal_user_id` | UUID |
| `client_id` | UUID NOT NULL |
| `invite_email` | VARCHAR(255) NOT NULL |
| `status` | VARCHAR(15) NOT NULL |
| `invite_token` | VARCHAR(255) |
| `invite_token_expires_at` | TIMESTAMPTZ |
| `invited_by` | UUID |
| `invited_at` | TIMESTAMPTZ NOT NULL |
| `accepted_at` | TIMESTAMPTZ |
| `revoked_by` | UUID |
| `revoked_at` | TIMESTAMPTZ |

### Practice intelligence

#### `acc_attention_snapshots`

One row per practice per day of Needs-attention counts, for trends (V1087).  *Created in V1087.*

| Column | Type |
|---|---|
| `tenant_id` | UUID NOT NULL |
| `snapshot_date` | DATE NOT NULL |
| `overdue_deadlines` | INTEGER NOT NULL |
| `deadlines_next_14` | INTEGER NOT NULL |
| `clients_late_documents` | INTEGER NOT NULL |
| `clients_fica_gap` | INTEGER NOT NULL |
| `unbilled_wip` | NUMERIC(15, 2) NOT NULL |
| `wip_over_60` | NUMERIC(15, 2) NOT NULL |
| `overdue_debtors` | NUMERIC(15, 2) NOT NULL |
| `service_runs_due` | INTEGER NOT NULL |
| `created_at` | TIMESTAMPTZ NOT NULL |

#### `acc_usage_snapshots`

One row per practice per day of usage meters (V1092).  *Created in V1092.*

| Column | Type |
|---|---|
| `tenant_id` | UUID NOT NULL |
| `snapshot_date` | DATE NOT NULL |
| `active_clients` | INTEGER NOT NULL |
| `staff_users` | INTEGER NOT NULL |
| `portal_users` | INTEGER NOT NULL |
| `branches` | INTEGER NOT NULL |
| `fee_notes_month` | INTEGER NOT NULL |
| `tax_documents_month` | INTEGER NOT NULL |
| `doc_requests_month` | INTEGER NOT NULL |
| `documents_stored` | INTEGER NOT NULL |
| `storage_bytes` | BIGINT NOT NULL |
| `created_at` | TIMESTAMPTZ NOT NULL |

<!--/GEN:TABLES-->

## 5. Shared tables the module uses but does not own

<!--GEN:SHARED-->
| Table | Used for |
|---|---|
| `acc_journal_entries / acc_journal_lines` | The practice's own general ledger. Fee note and payment postings go here, through the posting service. |
| `acc_posting_failures` | Queue of ledger postings that could not happen, with a plain reason, for someone to clear. |
| `acc_lock_dates / acc_lock_date_events` | The Accounting engine's lock date and its history. The Accountant module's own client months use `acc_periods`, not this. |
| `acc_public_holidays` | Used by the deadline engine to move a due date off a weekend or holiday. |
<!--/GEN:SHARED-->

## 6. Migration history for the module

| Migration | Adds |
|---|---|
| V58 | The original module: clients, deadlines, time, fee notes, journals, chart of accounts, FICA documents, workpapers |
| V59, V62, V158 | The `prac_` rename, the journal lines rebuild and the missing-table repair (section 3a) |
| V160 | Client portal identity |
| V283 | Address fields on clients |
| V395 | Client assignment and engagement sign-off |
| V401 | Practice letters, service schedules and runs |
| V1081 | `note` column on the workpaper audit log |
| V1082 | Write permission split (14 permissions) |
| V1083 | Read permission split (5 permissions) |
| V1084 | Closing and reopening a client month: `acc_period_events`, two permissions |
| V1085 | Client groups |
| V1086 | Ownership and director links |
| V1087 | Needs-attention daily snapshots |
| V1088 | Tax rule versions and approval; two permissions |
| V1089 | Tax invoices and credit notes; two permissions; immutability triggers |
| V1090 | Client engagement lifecycle |
| V1091 | Branches |
| V1092 | Usage snapshots |
| V1093 | FICA risk profile and PEP checks; two permissions |
| V1094 | Versioned risk rules, compliance officer, recorded assessments, two permissions |

The next free number is **V1095**.

## 7. Checking the schema against the code

- `mvn spring-boot:run` validates every entity against the schema at startup. A mismatch stops the app with the table and column named.
- Migrations V1088 to V1094 were run twice (re-runnable) on PostgreSQL 16 against stub tables for the tables they reference, including the triggers refusing updates and deletes. They were also applied by the real Flyway chain on 2026-12-03 (14 migrations, V1081 to V1094, no errors).
- The services' own SQL (the measuring queries for usage, the attention counts, the record and history queries for assessments) is exercised only when the app runs against a real database.
