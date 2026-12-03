# Recruitment Agency: data dictionary

Generated from the Flyway migrations (V221 to V1080) on 3 December 2026: 26 tables, `reca_` prefix, one `tenant_id` on every row. The column list is what the migrations create; Hibernate runs with `ddl-auto: validate`, so the entities must match it exactly. Applied migrations are never edited; a change is a new migration. Next free number: **V1081**.

Conventions: UUID primary keys; `created_at` / `updated_at` as `TIMESTAMPTZ`; money as `NUMERIC(14,2)`; optimistic locking through a `version` column on requisitions, candidates, placements and invoices; personal data is cleared (not the row) on erasure so history stays whole.

## How the tables relate

```
agency_profiles (1 per tenant)            agency_clients ──< client_contacts
                                                │        ──< client_interactions
                                                │        ──< client_agreements
                                                └──< requisitions ──< applications >── candidates ──< candidate_consents
                                                          │                                  │──< candidate_messages
                                                          │                                  │──< assessments
                                                          │                                  │──< candidate_portal_grants
                                                          │                                  └──< candidate_erasure_requests
                                                          ├──< placements ──< placement_stage_history
                                                          │        │──< client_feedback
                                                          │        └── invoices ──< payments / credit_notes / refunds
                                                          └──< interviews (candidate + requisition)
        temp_assignments (candidate + client) ──< timesheets ── invoices (billed weeks)
        portal_access_grants (client portal login ↔ client)      saved_searches      cv_access_log
```

Notes: a placement belongs to one candidate, one requisition and one client; an application can become a placement when it is submitted; a temp invoice is an ordinary `reca_invoices` row with no placement; feedback hangs off the placement (the candidate put forward to that client).

## Tables

### `reca_agency_profiles`

| Column | Type and rules | Added |
|---|---|---|
| `id` | UUID PRIMARY KEY DEFAULT gen_random_uuid() | V221 |
| `tenant_id` | UUID NOT NULL UNIQUE | V221 |
| `agency_name` | VARCHAR(255) NOT NULL | V221 |
| `registration_number` | VARCHAR(100) | V221 |
| `email` | VARCHAR(255) | V221 |
| `phone` | VARCHAR(50) | V221 |
| `physical_address` | TEXT | V221 |
| `logo_url` | VARCHAR(500) | V221 |
| `default_placement_fee_pct` | NUMERIC(5,2) NOT NULL DEFAULT 15.00 | V221 |
| `created_at` | TIMESTAMPTZ NOT NULL DEFAULT now() | V221 |
| `updated_at` | TIMESTAMPTZ NOT NULL DEFAULT now() | V221 |
| `logo_evidence_id` | UUID | V238 |
| `require_submission_consent` | BOOLEAN NOT NULL DEFAULT false | V1060 |
| `require_client_agreement` | BOOLEAN NOT NULL DEFAULT false | V1060 |
| `pea_registration_number` | VARCHAR(60) | V1068 |

### `reca_agency_clients`

| Column | Type and rules | Added |
|---|---|---|
| `id` | UUID PRIMARY KEY DEFAULT gen_random_uuid() | V221 |
| `tenant_id` | UUID NOT NULL | V221 |
| `trading_name` | VARCHAR(255) NOT NULL | V221 |
| `registration_number` | VARCHAR(100) | V221 |
| `industry` | VARCHAR(100) | V221 |
| `placement_fee_pct` | NUMERIC(5,2) | V221 |
| `guarantee_period_days` | INTEGER | V221 |
| `contact_name` | VARCHAR(255) | V221 |
| `contact_email` | VARCHAR(255) | V221 |
| `contact_phone` | VARCHAR(50) | V221 |
| `onboarded_at` | DATE | V221 |
| `status` | VARCHAR(20) NOT NULL DEFAULT 'ACTIVE' | V221 |
| `notes` | TEXT | V221 |
| `created_at` | TIMESTAMPTZ NOT NULL DEFAULT now() | V221 |
| `updated_at` | TIMESTAMPTZ NOT NULL DEFAULT now() | V221 |
| `deleted_at` | TIMESTAMPTZ | V221 |
| `version` | BIGINT NOT NULL DEFAULT 0 | V221 |
| `physical_address` | TEXT | V1066 |
| `city` | VARCHAR(100) | V1066 |
| `province` | VARCHAR(50) | V1066 |
| `postal_code` | VARCHAR(10) | V1066 |
| `website` | VARCHAR(255) | V1066 |
| `business_focus` | TEXT | V1066 |
| `company_size` | VARCHAR(20) | V1066 |
| `preferred_contact_method` | VARCHAR(20) | V1066 |
| `account_owner_name` | VARCHAR(200) | V1066 |

### `reca_requisitions`

| Column | Type and rules | Added |
|---|---|---|
| `id` | UUID PRIMARY KEY DEFAULT gen_random_uuid() | V222 |
| `tenant_id` | UUID NOT NULL | V222 |
| `client_id` | UUID NOT NULL REFERENCES reca_agency_clients(id) | V222 |
| `requisition_number` | VARCHAR(30) NOT NULL | V222 |
| `title` | VARCHAR(255) NOT NULL | V222 |
| `description` | TEXT | V222 |
| `salary_min` | NUMERIC(15,2) | V222 |
| `salary_max` | NUMERIC(15,2) | V222 |
| `location` | VARCHAR(255) | V222 |
| `employment_type` | VARCHAR(20) NOT NULL DEFAULT 'PERMANENT' | V222 |
| `status` | VARCHAR(20) NOT NULL DEFAULT 'OPEN' | V222 |
| `target_start_date` | DATE | V222 |
| `notes` | TEXT | V222 |
| `created_at` | TIMESTAMPTZ NOT NULL DEFAULT now() | V222 |
| `updated_at` | TIMESTAMPTZ NOT NULL DEFAULT now() | V222 |
| `filled_at` | TIMESTAMPTZ | V222 |
| `version` | BIGINT NOT NULL DEFAULT 0 | V1057 |
| `show_to_candidates` | BOOLEAN NOT NULL DEFAULT FALSE | V1064 |
| `candidate_summary` | TEXT | V1064 |
| `replacement_for_placement_id` | UUID | V1065 |
| `requirements` | TEXT | V1068 |
| `must_have_skills` | TEXT | V1068 |
| `nice_to_have_skills` | TEXT | V1068 |
| `min_experience_years` | INTEGER CHECK (min_experience_years IS NULL OR (min_experience_years >= 0 AND min_experience_years <= 60)) | V1068 |
| `min_qualification` | VARCHAR(150) | V1068 |
| `salary_period` | VARCHAR(10) NOT NULL DEFAULT 'MONTH' CHECK (salary_period IN ('MONTH', 'YEAR', 'HOUR')) | V1068 |
| `benefits` | TEXT | V1068 |
| `work_arrangement` | VARCHAR(10) CHECK (work_arrangement IS NULL OR work_arrangement IN ('ONSITE', 'HYBRID', 'REMOTE')) | V1068 |
| `province` | VARCHAR(50) | V1068 |
| `contract_months` | INTEGER CHECK (contract_months IS NULL OR contract_months > 0) | V1068 |
| `headcount` | INTEGER NOT NULL DEFAULT 1 CHECK (headcount >= 1) | V1068 |
| `hiring_contact_id` | UUID REFERENCES reca_client_contacts(id) | V1068 |
| `closing_date` | DATE | V1068 |
| `probation_months` | INTEGER CHECK (probation_months IS NULL OR (probation_months >= 0 AND probation_months <= 12)) | V1068 |
| `reports_to` | VARCHAR(150) | V1068 |
| `work_hours` | VARCHAR(200) | V1068 |
| `designated_group_preference` | BOOLEAN NOT NULL DEFAULT FALSE | V1068 |
| `ee_statement` | TEXT | V1068 |
| `inherent_requirements` | TEXT | V1068 |
| `vetting_checks` | TEXT | V1068 |
| `foreign_nationals_considered` | BOOLEAN NOT NULL DEFAULT TRUE | V1068 |
| `wording_confirmed_by` | VARCHAR(200) | V1068 |
| `wording_confirmed_at` | TIMESTAMPTZ | V1068 |

### `reca_candidates`

| Column | Type and rules | Added |
|---|---|---|
| `id` | UUID PRIMARY KEY DEFAULT gen_random_uuid() | V222 |
| `tenant_id` | UUID NOT NULL | V222 |
| `full_name` | VARCHAR(255) NOT NULL | V222 |
| `email` | VARCHAR(255) | V222 |
| `phone` | VARCHAR(50) | V222 |
| `current_title` | VARCHAR(255) | V222 |
| `current_employer` | VARCHAR(255) | V222 |
| `skills` | TEXT | V222 |
| `source` | VARCHAR(30) | V222 |
| `cv_file_name` | VARCHAR(255) | V222 |
| `cv_storage_key` | VARCHAR(500) | V222 |
| `notes` | TEXT | V222 |
| `status` | VARCHAR(20) NOT NULL DEFAULT 'ACTIVE' | V222 |
| `created_at` | TIMESTAMPTZ NOT NULL DEFAULT now() | V222 |
| `updated_at` | TIMESTAMPTZ NOT NULL DEFAULT now() | V222 |
| `cv_evidence_id` | UUID | V232 |
| `version` | BIGINT NOT NULL DEFAULT 0 | V1057 |
| `summary` | TEXT | V1067 |
| `city` | VARCHAR(100) | V1067 |
| `province` | VARCHAR(50) | V1067 |
| `willing_to_relocate` | BOOLEAN NOT NULL DEFAULT FALSE | V1067 |
| `notice_period` | VARCHAR(20) CHECK (notice_period IS NULL OR notice_period IN ('IMMEDIATE', 'ONE_WEEK', 'TWO_WEEKS', 'ONE_MONTH', 'TWO_MONTHS', 'THREE_MONTHS_PLUS')) | V1067 |
| `expected_salary` | NUMERIC(15,2) CHECK (expected_salary IS NULL OR expected_salary >= 0) | V1067 |
| `work_authorisation` | VARCHAR(25) CHECK (work_authorisation IS NULL OR work_authorisation IN ('SA_CITIZEN', 'PERMANENT_RESIDENT', 'WORK_PERMIT', 'NEEDS_PERMIT')) | V1067 |
| `work_permit_expires_on` | DATE | V1067 |
| `highest_qualification` | VARCHAR(150) | V1067 |
| `years_experience` | INTEGER CHECK (years_experience IS NULL OR (years_experience >= 0 AND years_experience <= 60)) | V1067 |
| `linkedin_url` | VARCHAR(255) | V1067 |
| `skills_key` | TEXT | V1074 |

### `reca_placements`

| Column | Type and rules | Added |
|---|---|---|
| `id` | UUID PRIMARY KEY DEFAULT gen_random_uuid() | V222 |
| `tenant_id` | UUID NOT NULL | V222 |
| `requisition_id` | UUID NOT NULL REFERENCES reca_requisitions(id) | V222 |
| `candidate_id` | UUID NOT NULL REFERENCES reca_candidates(id) | V222 |
| `client_id` | UUID NOT NULL REFERENCES reca_agency_clients(id) | V222 |
| `stage` | VARCHAR(30) NOT NULL DEFAULT 'SUBMITTED' | V222 |
| `offered_salary` | NUMERIC(15,2) | V222 |
| `placement_fee_amount` | NUMERIC(15,2) | V222 |
| `placed_at` | TIMESTAMPTZ | V222 |
| `guarantee_ends_at` | DATE | V222 |
| `notes` | TEXT | V222 |
| `created_at` | TIMESTAMPTZ NOT NULL DEFAULT now() | V222 |
| `updated_at` | TIMESTAMPTZ NOT NULL DEFAULT now() | V222 |
| `version` | BIGINT NOT NULL DEFAULT 0 | V1057 |
| `placement_fee_pct` | NUMERIC(5,2) | V1057 |
| `submission_consent_id` | UUID | V1060 |
| `submission_agreement_id` | UUID | V1060 |
| `submission_cv_evidence_id` | UUID | V1060 |
| `submitted_by` | UUID | V1060 |
| `submitted_at` | TIMESTAMPTZ | V1060 |
| `fee_source` | VARCHAR(20) | V1062 |
| `fee_agreement_id` | UUID | V1062 |

### `reca_placement_stage_history`

| Column | Type and rules | Added |
|---|---|---|
| `id` | UUID PRIMARY KEY DEFAULT gen_random_uuid() | V222 |
| `placement_id` | UUID NOT NULL REFERENCES reca_placements(id) | V222 |
| `from_stage` | VARCHAR(30) | V222 |
| `to_stage` | VARCHAR(30) NOT NULL | V222 |
| `notes` | TEXT | V222 |
| `changed_by` | UUID | V222 |
| `changed_at` | TIMESTAMPTZ NOT NULL DEFAULT now() | V222 |

### `reca_invoices`

| Column | Type and rules | Added |
|---|---|---|
| `id` | UUID PRIMARY KEY DEFAULT gen_random_uuid() | V223 |
| `tenant_id` | UUID NOT NULL | V223 |
| `client_id` | UUID NOT NULL REFERENCES reca_agency_clients(id) | V223 |
| `placement_id` | UUID NOT NULL UNIQUE REFERENCES reca_placements(id) | V223 |
| `invoice_number` | VARCHAR(30) NOT NULL | V223 |
| `description` | VARCHAR(500) NOT NULL | V223 |
| `invoice_date` | DATE NOT NULL | V223 |
| `due_date` | DATE NOT NULL | V223 |
| `subtotal` | NUMERIC(15,2) NOT NULL | V223 |
| `vat_amount` | NUMERIC(15,2) NOT NULL | V223 |
| `total` | NUMERIC(15,2) NOT NULL | V223 |
| `amount_paid` | NUMERIC(15,2) NOT NULL DEFAULT 0 | V223 |
| `status` | VARCHAR(20) NOT NULL DEFAULT 'DRAFT' | V223 |
| `sent_at` | TIMESTAMPTZ | V223 |
| `paid_at` | TIMESTAMPTZ | V223 |
| `created_at` | TIMESTAMPTZ NOT NULL DEFAULT now() | V223 |
| `credit_note_required` | BOOLEAN NOT NULL DEFAULT false | V226 |
| `credit_note_reason` | TEXT | V226 |
| `version` | BIGINT NOT NULL DEFAULT 0 | V1057 |
| `credited_amount` | NUMERIC(15,2) NOT NULL DEFAULT 0 | V1062 |
| `refunded_amount` | NUMERIC(15,2) NOT NULL DEFAULT 0 | V1065 |
| `kind` | VARCHAR(20) NOT NULL DEFAULT 'PLACEMENT' | V1073 |

### `reca_payments`

| Column | Type and rules | Added |
|---|---|---|
| `id` | UUID PRIMARY KEY DEFAULT gen_random_uuid() | V223 |
| `tenant_id` | UUID NOT NULL | V223 |
| `invoice_id` | UUID NOT NULL REFERENCES reca_invoices(id) | V223 |
| `amount` | NUMERIC(15,2) NOT NULL | V223 |
| `paid_date` | DATE NOT NULL | V223 |
| `method` | VARCHAR(30) | V223 |
| `reference` | VARCHAR(100) | V223 |
| `recorded_by_user_id` | UUID | V223 |
| `recorded_by_user_name` | VARCHAR(255) | V223 |
| `created_at` | TIMESTAMPTZ NOT NULL DEFAULT now() | V223 |
| `idempotency_key` | VARCHAR(100) | V1057 |

### `reca_portal_access_grants`

| Column | Type and rules | Added |
|---|---|---|
| `id` | UUID PRIMARY KEY DEFAULT gen_random_uuid() | V227 |
| `tenant_id` | UUID NOT NULL | V227 |
| `client_id` | UUID NOT NULL REFERENCES reca_agency_clients(id) | V227 |
| `portal_user_id` | UUID | V227 |
| `invite_email` | VARCHAR(255) NOT NULL | V227 |
| `status` | VARCHAR(20) NOT NULL DEFAULT 'PENDING' | V227 |
| `invite_token` | VARCHAR(100) UNIQUE | V227 |
| `invite_token_expires_at` | TIMESTAMPTZ | V227 |
| `invited_by` | UUID | V227 |
| `invited_at` | TIMESTAMPTZ NOT NULL DEFAULT now() | V227 |
| `accepted_at` | TIMESTAMPTZ | V227 |
| `revoked_by` | UUID | V227 |
| `revoked_at` | TIMESTAMPTZ | V227 |

### `reca_cv_access_log`

| Column | Type and rules | Added |
|---|---|---|
| `id` | UUID PRIMARY KEY DEFAULT gen_random_uuid() | V1057 |
| `tenant_id` | UUID NOT NULL | V1057 |
| `candidate_id` | UUID NOT NULL REFERENCES reca_candidates(id) | V1057 |
| `action` | VARCHAR(20) NOT NULL CHECK (action IN ('DOWNLOADED', 'UPLOADED')) | V1057 |
| `user_id` | UUID | V1057 |
| `user_name` | VARCHAR(255) | V1057 |
| `created_at` | TIMESTAMPTZ NOT NULL DEFAULT now() | V1057 |

### `reca_client_agreements`

| Column | Type and rules | Added |
|---|---|---|
| `id` | UUID PRIMARY KEY | V1060 |
| `tenant_id` | UUID NOT NULL | V1060 |
| `client_id` | UUID NOT NULL REFERENCES reca_agency_clients(id) | V1060 |
| `agreement_type` | VARCHAR(30) NOT NULL CHECK (agreement_type IN ('TERMS_OF_BUSINESS', 'RETAINER', 'EXCLUSIVE_MANDATE', 'CONTINGENT_MANDATE')) | V1060 |
| `title` | VARCHAR(200) NOT NULL | V1060 |
| `status` | VARCHAR(20) NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT', 'ACTIVE', 'TERMINATED')) | V1060 |
| `fee_pct` | NUMERIC(5,2) CHECK (fee_pct IS NULL OR (fee_pct >= 0 AND fee_pct <= 100)) | V1060 |
| `guarantee_days` | INT CHECK (guarantee_days IS NULL OR guarantee_days >= 0) | V1060 |
| `payment_terms_days` | INT CHECK (payment_terms_days IS NULL OR payment_terms_days >= 0) | V1060 |
| `is_exclusive` | BOOLEAN NOT NULL DEFAULT false | V1060 |
| `replacement_terms` | TEXT | V1060 |
| `valid_from` | DATE NOT NULL | V1060 |
| `valid_to` | DATE | V1060 |
| `signed_on` | DATE | V1060 |
| `signed_by_name` | VARCHAR(200) | V1060 |
| `notes` | TEXT | V1060 |
| `terminated_at` | TIMESTAMPTZ | V1060 |
| `termination_reason` | TEXT | V1060 |
| `created_by` | UUID | V1060 |
| `created_at` | TIMESTAMPTZ NOT NULL DEFAULT now() | V1060 |
| `updated_at` | TIMESTAMPTZ NOT NULL DEFAULT now() | V1060 |
| `version` | BIGINT NOT NULL DEFAULT 0 | V1060 |
| `signed_evidence_id` | UUID | V1065 |
| `signed_file_name` | VARCHAR(255) | V1065 |

### `reca_candidate_consents`

| Column | Type and rules | Added |
|---|---|---|
| `id` | UUID PRIMARY KEY | V1060 |
| `tenant_id` | UUID NOT NULL | V1060 |
| `candidate_id` | UUID NOT NULL REFERENCES reca_candidates(id) | V1060 |
| `purpose` | VARCHAR(30) NOT NULL CHECK (purpose IN ('TALENT_DATABASE', 'SUBMISSION_TO_CLIENTS')) | V1060 |
| `source` | VARCHAR(20) NOT NULL CHECK (source IN ('WRITTEN', 'EMAIL', 'VERBAL', 'ONLINE')) | V1060 |
| `statement_version` | VARCHAR(30) NOT NULL | V1060 |
| `statement_text` | TEXT NOT NULL | V1060 |
| `reference` | VARCHAR(300) | V1060 |
| `granted_on` | DATE NOT NULL | V1060 |
| `expires_on` | DATE NOT NULL | V1060 |
| `withdrawn_at` | TIMESTAMPTZ | V1060 |
| `withdrawn_by` | UUID | V1060 |
| `withdrawal_reason` | TEXT | V1060 |
| `recorded_by` | UUID | V1060 |
| `recorded_by_name` | VARCHAR(200) | V1060 |
| `created_at` | TIMESTAMPTZ NOT NULL DEFAULT now() | V1060 |

### `reca_applications`

| Column | Type and rules | Added |
|---|---|---|
| `id` | UUID PRIMARY KEY | V1061 |
| `tenant_id` | UUID NOT NULL | V1061 |
| `requisition_id` | UUID NOT NULL REFERENCES reca_requisitions(id) | V1061 |
| `candidate_id` | UUID NOT NULL REFERENCES reca_candidates(id) | V1061 |
| `stage` | VARCHAR(20) NOT NULL DEFAULT 'APPLIED' CHECK (stage IN ('APPLIED', 'SCREENING', 'SHORTLISTED', 'SUBMITTED', 'REJECTED', 'WITHDRAWN')) | V1061 |
| `source` | VARCHAR(20) | V1061 |
| `screening_score` | INT CHECK (screening_score IS NULL OR (screening_score >= 1 AND screening_score <= 5)) | V1061 |
| `screening_notes` | TEXT | V1061 |
| `rejection_reason` | TEXT | V1061 |
| `placement_id` | UUID REFERENCES reca_placements(id) | V1061 |
| `created_by` | UUID | V1061 |
| `created_at` | TIMESTAMPTZ NOT NULL DEFAULT now() | V1061 |
| `updated_at` | TIMESTAMPTZ NOT NULL DEFAULT now() | V1061 |
| `version` | BIGINT NOT NULL DEFAULT 0 | V1061 |

### `reca_credit_notes`

| Column | Type and rules | Added |
|---|---|---|
| `id` | UUID PRIMARY KEY | V1062 |
| `tenant_id` | UUID NOT NULL | V1062 |
| `invoice_id` | UUID NOT NULL REFERENCES reca_invoices(id) | V1062 |
| `placement_id` | UUID | V1062 |
| `credit_note_number` | VARCHAR(30) NOT NULL | V1062 |
| `reason` | TEXT NOT NULL | V1062 |
| `subtotal` | NUMERIC(15,2) NOT NULL | V1062 |
| `vat_amount` | NUMERIC(15,2) NOT NULL | V1062 |
| `total` | NUMERIC(15,2) NOT NULL CHECK (total > 0) | V1062 |
| `issued_by` | UUID | V1062 |
| `issued_by_name` | VARCHAR(200) | V1062 |
| `issued_at` | TIMESTAMPTZ NOT NULL DEFAULT now() | V1062 |

### `reca_candidate_portal_grants`

| Column | Type and rules | Added |
|---|---|---|
| `id` | UUID PRIMARY KEY | V1063 |
| `tenant_id` | UUID NOT NULL | V1063 |
| `candidate_id` | UUID NOT NULL REFERENCES reca_candidates(id) | V1063 |
| `portal_user_id` | UUID | V1063 |
| `invite_email` | VARCHAR(255) NOT NULL | V1063 |
| `status` | VARCHAR(20) NOT NULL DEFAULT 'PENDING' | V1063 |
| `invite_token` | VARCHAR(100) UNIQUE | V1063 |
| `invite_token_expires_at` | TIMESTAMPTZ | V1063 |
| `invited_by` | UUID | V1063 |
| `invited_at` | TIMESTAMPTZ NOT NULL | V1063 |
| `accepted_at` | TIMESTAMPTZ | V1063 |
| `revoked_by` | UUID | V1063 |
| `revoked_at` | TIMESTAMPTZ | V1063 |

### `reca_refunds`

| Column | Type and rules | Added |
|---|---|---|
| `id` | UUID PRIMARY KEY | V1065 |
| `tenant_id` | UUID NOT NULL | V1065 |
| `invoice_id` | UUID NOT NULL REFERENCES reca_invoices(id) | V1065 |
| `amount` | NUMERIC(15,2) NOT NULL CHECK (amount > 0) | V1065 |
| `refunded_on` | DATE NOT NULL | V1065 |
| `method` | VARCHAR(20) NOT NULL | V1065 |
| `reference` | VARCHAR(100) | V1065 |
| `bank_account_id` | UUID | V1065 |
| `recorded_by` | UUID | V1065 |
| `recorded_by_name` | VARCHAR(200) | V1065 |
| `created_at` | TIMESTAMPTZ NOT NULL DEFAULT now() | V1065 |

### `reca_candidate_erasure_requests`

| Column | Type and rules | Added |
|---|---|---|
| `id` | UUID PRIMARY KEY | V1065 |
| `tenant_id` | UUID NOT NULL | V1065 |
| `candidate_id` | UUID NOT NULL REFERENCES reca_candidates(id) | V1065 |
| `status` | VARCHAR(20) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'COMPLETED', 'REFUSED')) | V1065 |
| `requested_by` | UUID | V1065 |
| `requested_at` | TIMESTAMPTZ NOT NULL DEFAULT now() | V1065 |
| `reason` | TEXT | V1065 |
| `decided_by` | UUID | V1065 |
| `decided_by_name` | VARCHAR(200) | V1065 |
| `decided_at` | TIMESTAMPTZ | V1065 |
| `decision_note` | TEXT | V1065 |

### `reca_client_contacts`

| Column | Type and rules | Added |
|---|---|---|
| `id` | UUID PRIMARY KEY | V1066 |
| `tenant_id` | UUID NOT NULL | V1066 |
| `client_id` | UUID NOT NULL REFERENCES reca_agency_clients(id) | V1066 |
| `full_name` | VARCHAR(200) NOT NULL | V1066 |
| `job_title` | VARCHAR(150) | V1066 |
| `email` | VARCHAR(255) | V1066 |
| `phone` | VARCHAR(50) | V1066 |
| `role` | VARCHAR(20) NOT NULL DEFAULT 'OTHER' CHECK (role IN ('HIRING_MANAGER', 'HR', 'FINANCE', 'DECISION_MAKER', 'OTHER')) | V1066 |
| `is_primary` | BOOLEAN NOT NULL DEFAULT FALSE | V1066 |
| `receives_invoices` | BOOLEAN NOT NULL DEFAULT FALSE | V1066 |
| `created_at` | TIMESTAMPTZ NOT NULL DEFAULT now() | V1066 |
| `updated_at` | TIMESTAMPTZ NOT NULL DEFAULT now() | V1066 |
| `deleted_at` | TIMESTAMPTZ | V1066 |

### `reca_client_interactions`

| Column | Type and rules | Added |
|---|---|---|
| `id` | UUID PRIMARY KEY | V1066 |
| `tenant_id` | UUID NOT NULL | V1066 |
| `client_id` | UUID NOT NULL REFERENCES reca_agency_clients(id) | V1066 |
| `contact_id` | UUID REFERENCES reca_client_contacts(id) | V1066 |
| `kind` | VARCHAR(20) NOT NULL CHECK (kind IN ('CALL', 'EMAIL', 'MEETING', 'NOTE', 'OTHER')) | V1066 |
| `summary` | TEXT NOT NULL | V1066 |
| `occurred_at` | TIMESTAMPTZ NOT NULL | V1066 |
| `follow_up_on` | DATE | V1066 |
| `created_by` | UUID | V1066 |
| `created_by_name` | VARCHAR(200) | V1066 |
| `created_at` | TIMESTAMPTZ NOT NULL DEFAULT now() | V1066 |

### `reca_interviews`

| Column | Type and rules | Added |
|---|---|---|
| `id` | UUID PRIMARY KEY | V1069 |
| `tenant_id` | UUID NOT NULL | V1069 |
| `requisition_id` | UUID NOT NULL REFERENCES reca_requisitions(id) | V1069 |
| `candidate_id` | UUID NOT NULL REFERENCES reca_candidates(id) | V1069 |
| `round_number` | INT NOT NULL DEFAULT 1 CHECK (round_number BETWEEN 1 AND 10) | V1069 |
| `kind` | VARCHAR(20) NOT NULL CHECK (kind IN ('PHONE', 'VIDEO', 'IN_PERSON')) | V1069 |
| `scheduled_at` | TIMESTAMPTZ NOT NULL | V1069 |
| `duration_minutes` | INT NOT NULL CHECK (duration_minutes BETWEEN 15 AND 480) | V1069 |
| `location` | VARCHAR(300) | V1069 |
| `interviewer` | VARCHAR(200) | V1069 |
| `status` | VARCHAR(20) NOT NULL DEFAULT 'SCHEDULED' CHECK (status IN ('SCHEDULED', 'DONE', 'CANCELLED', 'NO_SHOW')) | V1069 |
| `outcome_notes` | TEXT | V1069 |
| `created_by` | UUID | V1069 |
| `created_by_name` | VARCHAR(200) | V1069 |
| `created_at` | TIMESTAMPTZ NOT NULL DEFAULT now() | V1069 |
| `updated_at` | TIMESTAMPTZ NOT NULL DEFAULT now() | V1069 |
| `version` | BIGINT NOT NULL DEFAULT 0 | V1069 |
| `invite_sent_at` | TIMESTAMPTZ | V1071 |
| `reminder_sent_at` | TIMESTAMPTZ | V1071 |
| `invite_sequence` | INT NOT NULL DEFAULT 0 | V1071 |
| `response_token` | VARCHAR(64) | V1077 |
| `candidate_response` | VARCHAR(10) | V1077 |
| `candidate_response_at` | TIMESTAMPTZ | V1077 |
| `candidate_response_note` | VARCHAR(300) | V1077 |
| `sms_sent_at` | TIMESTAMPTZ | V1077 |
| `result_rating` | SMALLINT | V1079 |
| `result_recommendation` | VARCHAR(12) | V1079 |
| `result_criteria` | TEXT | V1079 |
| `result_recorded_at` | TIMESTAMPTZ | V1079 |
| `result_recorded_by_name` | VARCHAR(200) | V1079 |

### `reca_candidate_messages`

| Column | Type and rules | Added |
|---|---|---|
| `id` | UUID PRIMARY KEY | V1069 |
| `tenant_id` | UUID NOT NULL | V1069 |
| `candidate_id` | UUID NOT NULL REFERENCES reca_candidates(id) | V1069 |
| `requisition_id` | UUID REFERENCES reca_requisitions(id) | V1069 |
| `channel` | VARCHAR(20) NOT NULL CHECK (channel IN ('PHONE', 'EMAIL', 'WHATSAPP', 'SMS', 'IN_PERSON', 'OTHER')) | V1069 |
| `direction` | VARCHAR(10) NOT NULL CHECK (direction IN ('SENT', 'RECEIVED')) | V1069 |
| `summary` | TEXT NOT NULL | V1069 |
| `occurred_at` | TIMESTAMPTZ NOT NULL | V1069 |
| `created_by` | UUID | V1069 |
| `created_by_name` | VARCHAR(200) | V1069 |
| `created_at` | TIMESTAMPTZ NOT NULL DEFAULT now() | V1069 |

### `reca_saved_searches`

| Column | Type and rules | Added |
|---|---|---|
| `id` | UUID PRIMARY KEY | V1070 |
| `tenant_id` | UUID NOT NULL | V1070 |
| `name` | VARCHAR(60) NOT NULL | V1070 |
| `city` | VARCHAR(100) | V1070 |
| `province` | VARCHAR(50) | V1070 |
| `notice_period` | VARCHAR(30) | V1070 |
| `work_auth` | VARCHAR(30) | V1070 |
| `min_years` | INT CHECK (min_years IS NULL OR (min_years >= 0 AND min_years <= 60)) | V1070 |
| `has_cv` | BOOLEAN NOT NULL DEFAULT FALSE | V1070 |
| `skills` | VARCHAR(300) | V1070 |
| `created_by` | UUID | V1070 |
| `created_by_name` | VARCHAR(200) | V1070 |
| `created_at` | TIMESTAMPTZ NOT NULL DEFAULT now() | V1070 |
| `updated_at` | TIMESTAMPTZ NOT NULL DEFAULT now() | V1070 |

### `reca_temp_assignments`

| Column | Type and rules | Added |
|---|---|---|
| `id` | UUID PRIMARY KEY | V1072 |
| `tenant_id` | UUID NOT NULL | V1072 |
| `client_id` | UUID NOT NULL REFERENCES reca_agency_clients(id) | V1072 |
| `candidate_id` | UUID NOT NULL REFERENCES reca_candidates(id) | V1072 |
| `role_title` | VARCHAR(150) NOT NULL | V1072 |
| `start_date` | DATE NOT NULL | V1072 |
| `end_date` | DATE | V1072 |
| `pay_rate` | NUMERIC(10,2) NOT NULL CHECK (pay_rate >= 0) | V1072 |
| `bill_rate` | NUMERIC(10,2) NOT NULL CHECK (bill_rate > 0) | V1072 |
| `overtime_after_hours` | NUMERIC(5,2) NOT NULL DEFAULT 45 CHECK (overtime_after_hours > 0 AND overtime_after_hours <= 168) | V1072 |
| `overtime_pay_mult` | NUMERIC(4,2) NOT NULL DEFAULT 1.5 CHECK (overtime_pay_mult >= 1 AND overtime_pay_mult <= 3) | V1072 |
| `overtime_bill_mult` | NUMERIC(4,2) NOT NULL DEFAULT 1.5 CHECK (overtime_bill_mult >= 1 AND overtime_bill_mult <= 3) | V1072 |
| `status` | VARCHAR(20) NOT NULL DEFAULT 'ACTIVE' | V1072 |
| `notes` | VARCHAR(1000) | V1072 |
| `created_by_name` | VARCHAR(200) | V1072 |
| `created_at` | TIMESTAMPTZ NOT NULL DEFAULT now() | V1072 |
| `updated_at` | TIMESTAMPTZ NOT NULL DEFAULT now() | V1072 |
| `version` | BIGINT NOT NULL DEFAULT 0 | V1072 |
| `sunday_pay_mult` | NUMERIC(4,2) NOT NULL DEFAULT 1 CHECK (sunday_pay_mult BETWEEN 1 AND 3) | V1075 |
| `sunday_bill_mult` | NUMERIC(4,2) NOT NULL DEFAULT 1 CHECK (sunday_bill_mult BETWEEN 1 AND 3) | V1075 |
| `holiday_pay_mult` | NUMERIC(4,2) NOT NULL DEFAULT 1 CHECK (holiday_pay_mult BETWEEN 1 AND 3) | V1075 |
| `holiday_bill_mult` | NUMERIC(4,2) NOT NULL DEFAULT 1 CHECK (holiday_bill_mult BETWEEN 1 AND 3) | V1075 |

### `reca_timesheets`

| Column | Type and rules | Added |
|---|---|---|
| `id` | UUID PRIMARY KEY | V1072 |
| `tenant_id` | UUID NOT NULL | V1072 |
| `assignment_id` | UUID NOT NULL REFERENCES reca_temp_assignments(id) | V1072 |
| `week_start` | DATE NOT NULL | V1072 |
| `hours_mon` | NUMERIC(4,2) NOT NULL DEFAULT 0 CHECK (hours_mon BETWEEN 0 AND 24) | V1072 |
| `hours_tue` | NUMERIC(4,2) NOT NULL DEFAULT 0 CHECK (hours_tue BETWEEN 0 AND 24) | V1072 |
| `hours_wed` | NUMERIC(4,2) NOT NULL DEFAULT 0 CHECK (hours_wed BETWEEN 0 AND 24) | V1072 |
| `hours_thu` | NUMERIC(4,2) NOT NULL DEFAULT 0 CHECK (hours_thu BETWEEN 0 AND 24) | V1072 |
| `hours_fri` | NUMERIC(4,2) NOT NULL DEFAULT 0 CHECK (hours_fri BETWEEN 0 AND 24) | V1072 |
| `hours_sat` | NUMERIC(4,2) NOT NULL DEFAULT 0 CHECK (hours_sat BETWEEN 0 AND 24) | V1072 |
| `hours_sun` | NUMERIC(4,2) NOT NULL DEFAULT 0 CHECK (hours_sun BETWEEN 0 AND 24) | V1072 |
| `status` | VARCHAR(20) NOT NULL DEFAULT 'DRAFT' | V1072 |
| `notes` | VARCHAR(500) | V1072 |
| `submitted_at` | TIMESTAMPTZ | V1072 |
| `decided_by_name` | VARCHAR(200) | V1072 |
| `decided_at` | TIMESTAMPTZ | V1072 |
| `reject_reason` | VARCHAR(500) | V1072 |
| `regular_hours` | NUMERIC(6,2) | V1072 |
| `overtime_hours` | NUMERIC(6,2) | V1072 |
| `pay_amount` | NUMERIC(12,2) | V1072 |
| `bill_amount` | NUMERIC(12,2) | V1072 |
| `created_at` | TIMESTAMPTZ NOT NULL DEFAULT now() | V1072 |
| `updated_at` | TIMESTAMPTZ NOT NULL DEFAULT now() | V1072 |
| `version` | BIGINT NOT NULL DEFAULT 0 | V1072 |
| `invoice_id` | UUID REFERENCES reca_invoices(id) | V1073 |
| `holiday_mask` | INT NOT NULL DEFAULT 0 CHECK (holiday_mask BETWEEN 0 AND 127) | V1075 |
| `sunday_hours` | NUMERIC(6,2) | V1075 |
| `holiday_hours` | NUMERIC(6,2) | V1075 |
| `client_response` | VARCHAR(10) | V1076 |
| `client_response_name` | VARCHAR(200) | V1076 |
| `client_response_at` | TIMESTAMP WITH TIME ZONE | V1076 |
| `client_comment` | VARCHAR(500) | V1076 |

### `reca_assessments`

| Column | Type and rules | Added |
|---|---|---|
| `id` | UUID PRIMARY KEY | V1078 |
| `tenant_id` | UUID NOT NULL | V1078 |
| `candidate_id` | UUID NOT NULL REFERENCES reca_candidates(id) | V1078 |
| `requisition_id` | UUID REFERENCES reca_requisitions(id) | V1078 |
| `kind` | VARCHAR(30) NOT NULL | V1078 |
| `title` | VARCHAR(120) NOT NULL | V1078 |
| `provider` | VARCHAR(120) | V1078 |
| `assessed_on` | DATE NOT NULL | V1078 |
| `status` | VARCHAR(12) NOT NULL | V1078 |
| `result` | VARCHAR(14) | V1078 |
| `score` | NUMERIC(10,2) | V1078 |
| `max_score` | NUMERIC(10,2) | V1078 |
| `notes` | TEXT | V1078 |
| `file_evidence_id` | UUID | V1078 |
| `file_name` | VARCHAR(255) | V1078 |
| `recorded_by` | UUID | V1078 |
| `recorded_by_name` | VARCHAR(200) | V1078 |
| `created_at` | TIMESTAMPTZ NOT NULL DEFAULT now() | V1078 |
| `updated_at` | TIMESTAMPTZ NOT NULL DEFAULT now() | V1078 |

### `reca_client_feedback`

| Column | Type and rules | Added |
|---|---|---|
| `id` | UUID PRIMARY KEY | V1080 |
| `tenant_id` | UUID NOT NULL | V1080 |
| `placement_id` | UUID NOT NULL REFERENCES reca_placements(id) | V1080 |
| `candidate_id` | UUID NOT NULL REFERENCES reca_candidates(id) | V1080 |
| `requisition_id` | UUID NOT NULL REFERENCES reca_requisitions(id) | V1080 |
| `client_id` | UUID NOT NULL | V1080 |
| `interview_id` | UUID REFERENCES reca_interviews(id) | V1080 |
| `verdict` | VARCHAR(10) NOT NULL | V1080 |
| `rating` | SMALLINT | V1080 |
| `comment` | VARCHAR(1000) | V1080 |
| `given_by_name` | VARCHAR(200) NOT NULL | V1080 |
| `source` | VARCHAR(14) NOT NULL | V1080 |
| `recorded_by_name` | VARCHAR(200) | V1080 |
| `portal_user_id` | UUID | V1080 |
| `created_at` | TIMESTAMPTZ NOT NULL DEFAULT now() | V1080 |
