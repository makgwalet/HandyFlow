# Insurance Brokerage: tables

*Generated from the Flyway migrations. 41 `insbrok_*` tables. Columns include later `ADD COLUMN`s. Constraints, triggers and indexes are in the migration of each table; the most important are described in `IB_03`, `IB_05` and `IB_06`. Branch names are not a table: they are labels (kind BRANCH) in `insbrok_client_labels`.*

## Core: clients, insurers, policies

| Table | Since | Columns |
| --- | --- | --- |
| `insbrok_clients` | V268 | id, tenant_id, client_name, client_type, registration_or_id_number, contact_name, contact_email, contact_phone, address, default_commission_rate_pct, notes, active, updated_at, deleted_at, adviser_user_id, stage_label_id, branch_label_id |
| `insbrok_endorsements` | V1387 | id, tenant_id, policy_id, client_id, endorsement_type, effective_date, description, premium_change, status, insurer_reference, decline_reason, updated_at |
| `insbrok_insurers` | V268 | id, tenant_id, name, contact_name, contact_email, contact_phone, notes, active, updated_at, deleted_at |
| `insbrok_policies` | V268 | id, tenant_id, client_id, insurer_id, policy_number, quote_reference, line_of_business, asset_type, asset_reference, sum_insured, premium_amount, premium_frequency, excess_amount, commission_rate_pct, start_date, expiry_date, status, bound_at, activated_at, cancelled_date, cancel_reason, renewal_of_policy_id, expiry_reminder_sent_at, notes, updated_at, expiry_reminder_stage |
| `insbrok_policy_documents` | V1475 | id, tenant_id, policy_id, doc_type, file_name, content_type, size_bytes, storage_key, shared_with_client, shared_at, uploaded_by, uploaded_name, uploaded_at |
| `insbrok_policy_splits` | V1473 | id, tenant_id, policy_id, adviser_user_id, percent, effective_from |
| `insbrok_renewal_outcomes` | V1385 | id, tenant_id, policy_id, expiry_date, outcome, note, recorded_by, recorded_at |

## Commission and money

| Table | Since | Columns |
| --- | --- | --- |
| `insbrok_clawbacks` | V1376 | id, tenant_id, expected_id, amount, reason, status, withdrawn_by, withdrawn_at |
| `insbrok_client_fees` | V1390 | id, tenant_id, client_id, policy_id, fee_type_id, fee_type_name, amount, charged_on, reference, note, status, paid_on, waive_reason, updated_at |
| `insbrok_commission_agreements` | V1374 | id, tenant_id, insurer_id, line_of_business, rate_pct, effective_from, effective_to, active, notes |
| `insbrok_commission_credit_notes` | V1471 | id, tenant_id, invoice_id, credit_note_number, subtotal, vat_amount, total, reason, issued_on, issued_by |
| `insbrok_commission_invoices` | V268 | id, tenant_id, client_id, policy_id, invoice_number, description, invoice_date, due_date, subtotal, vat_amount, total, amount_paid, status, sent_at, paid_at, credited_amount |
| `insbrok_commission_payments` | V1372 | id, tenant_id, invoice_id, amount, recorded_by, recorded_at, bank_account_id |
| `insbrok_expected_commissions` | V1374 | id, tenant_id, policy_id, insurer_id, term_start, term_end, premium, rate_pct, rate_source, amount, status |
| `insbrok_statement_lines` | V1375 | id, tenant_id, statement_id, policy_number, description, amount, expected_id, matched_by, matched_at |
| `insbrok_statements` | V1375 | id, tenant_id, insurer_id, reference, statement_date, period_from, period_to, status, closed_at |

## Client relationship

| Table | Since | Columns |
| --- | --- | --- |
| `insbrok_advice_records` | V1394 | id, tenant_id, client_id, kind, occurred_on, policy_id, needs_discussed, cover_considered, advice_summary, client_decision, correction_of_id, correction_note, recorded_by |
| `insbrok_client_comms` | V1384 | id, tenant_id, client_id, occurred_on, channel, summary, follow_up_on, follow_up_done |
| `insbrok_client_contacts` | V1382 | id, tenant_id, client_id, full_name, role, email, phone, preferred_channel, is_primary, authorised_to_instruct, notes, ended_on, updated_at |
| `insbrok_client_group_members` | V1382 | group_id, tenant_id, client_id, member_role, added_at |
| `insbrok_client_groups` | V1382 | id, tenant_id, name, group_type |
| `insbrok_client_labels` | V1384 | id, tenant_id, kind, name, active |
| `insbrok_client_links` | V1474 | id, tenant_id, client_id, label, token_hash, expires_at, revoked_at, last_used_at, use_count, show_fees |
| `insbrok_client_onboarding` | V1383 | client_id, tenant_id, started_at, started_by |
| `insbrok_client_segments` | V1384 | client_id, label_id, tenant_id, added_by, added_at |
| `insbrok_leads` | V1386 | id, tenant_id, name, lead_type, contact_name, contact_email, contact_phone, source, interest, expected_premium, notes, stage_label_id, status, lost_reason, owner_user_id, converted_client_id, updated_at, closed_at |
| `insbrok_onboarding_decisions` | V1383 | id, tenant_id, client_id, decision, note, decided_by, decided_at |
| `insbrok_onboarding_items` | V1383 | id, tenant_id, client_id, item_name, required, status, evidence_reference, waive_reason, received_on, verified_on, verified_by, updated_by, updated_at |
| `insbrok_onboarding_templates` | V1383 | id, tenant_id, client_type, item_name, description, required, active |
| `insbrok_user_branches` | V1391 | tenant_id, user_id, branch_label_id, updated_at |

## Quotes

| Table | Since | Columns |
| --- | --- | --- |
| `insbrok_products` | V1393 | id, tenant_id, insurer_id, name, line_of_business, notes, active |
| `insbrok_quote_comparisons` | V1393 | id, tenant_id, request_id, version, snapshot, presented |
| `insbrok_quote_requests` | V1393 | id, tenant_id, client_id, line_of_business, description, status, accepted_quote_id, policy_id, outcome_note, updated_at |
| `insbrok_quotes` | V1393 | id, tenant_id, request_id, insurer_id, product_id, product_name, premium, frequency, excess, sum_insured, received_on, valid_until, limits, exclusions, conditions, benefits, adviser_note, updated_at |

## Service and governance

| Table | Since | Columns |
| --- | --- | --- |
| `insbrok_claims` | V1388 | id, tenant_id, policy_id, client_id, incident_date, reported_on, description, amount_claimed, amount_settled, status, insurer_reference, outcome_note, updated_at |
| `insbrok_complaints` | V1389 | id, tenant_id, client_id, received_on, subject, details, status, handler_user_id, outcome_note, resolved_on, closed_on, updated_at |
| `insbrok_governance_settings` | V1392 | tenant_id, expiry_window_days, yearly_hours_note, updated_by, updated_at |
| `insbrok_representatives` | V1392 | id, tenant_id, person_name, user_id, role_title, reference, start_date, end_date, status, updated_at |
| `insbrok_training` | V1392 | id, tenant_id, representative_id, activity, provider, completed_on, hours, status, void_reason |

## Settings and history

| Table | Since | Columns |
| --- | --- | --- |
| `insbrok_history` | V1377 | id, tenant_id, entity_type, entity_id, action, summary, actor_id |
| `insbrok_settings` | V1373 | tenant_id, vat_rate_pct, updated_by, updated_at, client_invoice_on_activation, adviser_scope_on, renewal_lookahead_days, branch_scope_on, credit_on_cancel |
