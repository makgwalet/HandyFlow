# HR module: tables

*Generated from the Flyway migrations (`platform/src/main/resources/db/migration`). 96 `hr_*` tables. Column lists include columns added later by `ALTER TABLE ... ADD COLUMN`. Constraints, triggers and indexes are in the migration named in each row. The separate Payroll Bureau module (`pay_*` tables) is documented elsewhere.*

## Employee master & people

| Table | Since | Columns |
| --- | --- | --- |
| `hr_career_events` | V546 | id, tenant_id, employee_id, kind, event_date, end_date, employer, job_title, department, from_value, to_value, note, pay_related, auto, removed_at, removed_by |
| `hr_employee_access_review` | V487 | id, tenant_id, role_id, role_name, users_in_role, legacy_held, granted, needs_review, note |
| `hr_employee_assignment` | V1461 | tenant_id, employee_id, cost_centre_id, pay_group_id, set_by, set_at |
| `hr_employee_assignment_history` | V1461 | id, tenant_id, employee_id, old_cost_centre_id, new_cost_centre_id, old_pay_group_id, new_pay_group_id, reason, changed_by, changed_at |
| `hr_employee_audit` | V487 | id, tenant_id, employee_id, action, detail, actor_id |
| `hr_employee_benefits` | V501 | id, tenant_id, employee_id, kind, monthly_amount, effective_from, effective_to, description, reason, ended_by, ended_at |
| `hr_employee_changes` | V487 | id, tenant_id, employee_id, change_type, old_values, new_values, effective_from, reason, status, requested_by, requested_at, decided_by, decided_at, decision_note, self_approved, applied_at |
| `hr_employee_drafts` | V588 | id, tenant_id, owner_id, label, step, payload, updated_at |
| `hr_employee_portal_access_grants` | V244 | id, tenant_id, employee_id, portal_user_id, invite_email, status, invite_token, invite_token_expires_at, invited_by, invited_at, accepted_at, revoked_by, revoked_at |
| `hr_employee_relatives` | V546 | id, tenant_id, employee_id, kind, full_name, relationship, phone, email, date_of_birth, address, beneficiary, beneficiary_percent, notes, updated_at, removed_at, removed_by |
| `hr_employee_schedules` | V491 | id, tenant_id, employee_id, schedule_id, assigned_by, assigned_at, version |
| `hr_employees` | V22 | id, tenant_id, employee_number, first_name, last_name, id_number, tax_number, date_of_birth, gender, race, disability, nationality, email, phone, address, employment_type, job_title, department, manager_id, start_date, end_date, status, salary_type, gross_salary, pay_frequency, bank_name, bank_account_number, bank_branch_code, medical_aid_contribution, pension_contribution, travel_allowance, emergency_contact_name, emergency_contact_phone, emergency_contact_relation, notes, updated_at, deleted_at, version, user_id, end_type, notice_given_on, eti_prior_months, eti_excluded_reason, passport_number, bank_account_type, id_number_hash, anonymised_at, anonymised_by, occupational_level |
| `hr_status_change_requests` | V598 | id, tenant_id, employee_id, from_status, to_status, reason, emergency, status, requested_by, requested_at, decided_by, decided_at, decision_note, applied_at, sole_exception, review_due_at, review_outcome, reviewed_by, reviewed_at, review_note |
| `hr_termination_requests` | V593 | id, tenant_id, employee_id, end_date, reason, end_type, notice_given_on, status, requested_by, requested_at, decided_by, decided_at, decision_note |

## Leave

| Table | Since | Columns |
| --- | --- | --- |
| `hr_leave_balances` | V22 | id, tenant_id, employee_id, leave_year, leave_type, 'MATERNITY','PATERNITY','UNPAID','STUDY')),, entitled_days, taken_days, pending_days, updated_at |
| `hr_leave_entitlement_company` | V1455 | tenant_id, annual_days, sick_days, family_days, count_by_schedule, set_by, set_at |
| `hr_leave_entitlement_employee` | V1455 | tenant_id, employee_id, annual_days, sick_days, family_days, set_by, set_at |
| `hr_leave_entitlement_history` | V1455 | id, tenant_id, employee_id, scope, old_values, new_values, reason, changed_by, changed_at |
| `hr_leave_ledger` | V488 | id, tenant_id, employee_id, leave_type, entry_date, kind, days, request_id, period_key, note |
| `hr_leave_pay_rule_history` | V1452 | id, tenant_id, leave_type, old_mode, old_percent, new_mode, new_percent, reason, changed_by, changed_at |
| `hr_leave_pay_rules` | V1452 | tenant_id, leave_type, pay_mode, pay_percent, set_by, set_at, (pay_mode, OR |
| `hr_leave_policy` | V500 | tenant_id, carry_over_cap_days, effective_year, agreement_ref, updated_by, updated_at, carry_expiry_months |
| `hr_leave_requests` | V22 | id, tenant_id, employee_id, leave_type, start_date, end_date, days_requested, reason, status, approved_by, approved_at, rejection_reason, updated_at, half_day |
| `hr_leave_settings` | V488 | tenant_id, ledger_start_date |

## Attendance, overtime, schedules

| Table | Since | Columns |
| --- | --- | --- |
| `hr_attendance_entries` | V491 | id, tenant_id, employee_id, work_date, clock_in, clock_out, source, status, updated_at, version |
| `hr_attendance_log` | V491 | id, tenant_id, entry_id, action, old_in, old_out, new_in, new_out, reason, done_by, done_at |
| `hr_overtime_claims` | V492 | id, tenant_id, employee_id, work_date, kind, minutes, multiplier, hourly_rate, amount, status, requested_by, decided_by, decided_at, decision_note, pay_run_id, updated_at, version |
| `hr_work_schedules` | V491 | id, tenant_id, name, days, start_time, end_time, break_minutes, is_default, active, updated_at, version |

## Onboarding

| Table | Since | Columns |
| --- | --- | --- |
| `hr_onboarding_tasks` | V490 | id, tenant_id, onboarding_id, title, description, category, required, due_date, assignee_id, status, note, resolved_by, resolved_at, sort_order, version |
| `hr_onboarding_templates` | V490 | id, tenant_id, title, description, category, required, due_offset_days, due_basis, sort_order, active, updated_at |
| `hr_onboardings` | V490 | id, tenant_id, employee_id, start_date, probation_end_date, status, started_by, completed_by, completed_at, cancel_reason, updated_at, version |

## Employee relations

| Table | Since | Columns |
| --- | --- | --- |
| `hr_disciplinary` | V22 | id, tenant_id, employee_id, incident_date, incident_type, 'FINAL_WARNING','SUSPENSION','DISMISSAL')),, description, outcome, hearing_date, issued_by, acknowledged, acknowledged_at, updated_at |
| `hr_er_charges` | V493 | id, tenant_id, case_id, seq, charge, finding, finding_note |
| `hr_er_counters` | V493 | tenant_id, year, last_no |
| `hr_er_events` | V493 | id, tenant_id, case_id, action, note, visible_to_employee, done_by, done_at |
| `hr_er_policy` | V493 | tenant_id, notice_hours, verbal_months, written_months, final_months, appeal_days, grievance_response_days, min_review_days, updated_by, updated_at |
| `hr_er_steps` | V493 | id, tenant_id, case_id, code, label, seq, done_on, done_by, note |

## Letters

| Table | Since | Columns |
| --- | --- | --- |
| `hr_letter_counters` | V494 | tenant_id, year, last_no |
| `hr_letter_events` | V494 | id, tenant_id, letter_id, action, note, done_by, done_at |
| `hr_letter_templates` | V494 | id, tenant_id, code, name, category, subject, body, requires_ack, active, customised, revision, updated_by, updated_at, version |
| `hr_letters` | V494 | id, tenant_id, number, template_id, template_code, template_name, template_revision, employee_id, case_id, subject, body, status, requires_ack, issued_on, issued_at, issued_by, file_key, file_name, file_sha256, acknowledged_at, acknowledged_by, voided_at, voided_by, void_reason, updated_at, version |

## Performance

| Table | Since | Columns |
| --- | --- | --- |
| `hr_perf_checkins` | V495 | id, tenant_id, plan_id, on_date, progress, note, done_by, done_at |
| `hr_perf_cycles` | V495 | id, tenant_id, name, period_start, period_end, self_due, manager_due, include_360, status, launched_at, launched_by, closed_at, closed_by, updated_at, version |
| `hr_perf_events` | V495 | id, tenant_id, kind, ref_id, action, note, done_by, done_at |
| `hr_perf_feedback` | V495 | id, tenant_id, review_id, provider_id, relationship, status, rating, strengths, improvements, decline_reason, requested_by, requested_at, responded_at, version |
| `hr_perf_goals` | V495 | id, tenant_id, employee_id, cycle_id, title, description, measure, due_date, status, progress, set_by, approved_by, approved_at, closed_by, closed_at, outcome_note, updated_at, version |
| `hr_perf_plans` | V495 | id, tenant_id, employee_id, owner_id, case_id, review_id, title, shortfall, standard, support, start_date, end_date, status, communicated_on, closed_on, outcome_note, ack_at, ack_by, employee_comment, updated_at, version |
| `hr_perf_reviews` | V495 | id, tenant_id, cycle_id, employee_id, reviewer_id, job_title, status, self_rating, self_comment, self_at, mgr_rating, mgr_comment, mgr_at, mgr_by, final_rating, calibrated, calibration_reason, shared_at, shared_by, ack_at, ack_by, employee_comment, excluded_reason, updated_at, version |

## Payroll runs & payslips

| Table | Since | Columns |
| --- | --- | --- |
| `hr_cost_centres` | V1461 | id, tenant_id, code, name, active |
| `hr_deduction_events` | V1459 | id, tenant_id, deduction_id, event, detail, reason, actor, at |
| `hr_deduction_takes` | V1459 | id, tenant_id, deduction_id, pay_run_id, employee_id, amount, due |
| `hr_deductions` | V1459 | id, tenant_id, employee_id, kind, description, instalment, total_owed, start_date, priority, consent_ref, status, ended_at, end_reason |
| `hr_pay_adjustments` | V526 | id, tenant_id, employee_id, kind, amount, pay_from, description, relates_from, relates_to, reason, status, pay_run_id, cancelled_by, cancelled_at, cancel_reason, corrects_payslip_id, directive_number |
| `hr_pay_groups` | V1461 | id, tenant_id, name, active |
| `hr_pay_run_events` | V486 | id, tenant_id, pay_run_id, action, from_status, to_status, actor_id, note |
| `hr_pay_run_payments` | V527 | id, tenant_id, pay_run_id, payslip_id, employee_id, amount, beneficiary_name, bank_name, branch_code, account_number, reference, status, exported_at, paid_at, paid_by, returned_at, returned_by, return_reason, exported_by, account_type |
| `hr_pay_run_scope` | V1461 | tenant_id, pay_run_id, pay_group_id |
| `hr_pay_run_warnings` | V1450 | id, tenant_id, pay_run_id, position, message, employee_id |
| `hr_pay_runs` | V22 | id, tenant_id, pay_run_number, period_start, period_end, pay_date, tax_year, status, total_gross, total_paye, total_uif, total_sdl, total_net, employee_count, notes, processed_at, updated_at, prepared_by |
| `hr_payroll_access_review` | V486 | id, tenant_id, role_id, role_name, users_in_role, legacy_held, granted, needs_review, note |
| `hr_payroll_settings` | V486 | tenant_id, allow_self_approval, updated_by, updated_at, bank_nominated_branch, tax_method, eti_enabled, sdl_wide_base |
| `hr_payslip_delivery_settings` | V1466 | tenant_id, email_enabled, set_by, set_at |
| `hr_payslip_delivery_settings_history` | V1466 | id, tenant_id, old_enabled, new_enabled, reason, changed_by, changed_at |
| `hr_payslip_email_log` | V1466 | id, tenant_id, pay_run_id, payslip_id, employee_id, sent_to, status, detail, attempted_at, attempted_by |
| `hr_payslip_notes` | V1472 | id, tenant_id, pay_run_id, employee_id, note, withdrawn_by, withdrawn_at |
| `hr_payslips` | V22 | id, tenant_id, pay_run_id, employee_id, gross_salary, overtime_amount, bonus_amount, travel_allowance, other_earnings, total_earnings, paye_amount, uif_employee, medical_aid, pension, other_deductions, total_deductions, uif_employer, sdl_amount, net_pay, ytd_gross, ytd_paye, ytd_uif, taxable_income, tax_before_rebate, tax_year, medical_tax_credit, days_in_period, employer_medical, back_pay_amount, notice_pay_amount, regular_taxable, paye_regular, eti_amount, eti_month, severance_amount, agreed_deductions, uif_base |
| `hr_recurring_earning_events` | V1460 | id, tenant_id, earning_id, event, detail, reason, actor, at |
| `hr_recurring_earnings` | V1460 | id, tenant_id, employee_id, description, amount, start_date, end_date, basis, status, ended_at, end_reason |
| `hr_run_cost_centre` | V1461 | tenant_id, pay_run_id, employee_id, cost_centre_id |

## Statutory & tax

| Table | Since | Columns |
| --- | --- | --- |
| `hr_emp201` | V22 | id, tenant_id, pay_run_id, period_start, period_end, due_date, total_paye, total_uif, total_sdl, total_payable, status, submitted_at, payment_ref, updated_at, submitted_by, paid_on, paid_amount, paid_by, paid_at, total_eti, eti_carried, tax_month |
| `hr_emp201_runs` | V540 | pay_run_id, emp201_id |
| `hr_eti_rules` | V539 | id, effective_from, effective_to, full_month_min, remuneration_cap, max_first, max_second, taper_start, taper_rate_first, taper_rate_second, note |
| `hr_medical_scheme_memberships` | V485 | id, tenant_id, employee_id, scheme_name, member_number, dependants, effective_from, effective_to, notes, employee_contribution |
| `hr_statutory_tax_years` | V485 | tax_year, label, effective_from, effective_to, uif_monthly_ceiling, uif_rate_employee, uif_rate_employer, sdl_rate, sdl_threshold, retirement_cap_amount, retirement_cap_pct, travel_taxable_pct, mtc_taxpayer, mtc_first_dependant, mtc_additional, status, source_note, approved_by, approved_at, approval_note, prepared_by, prepared_at |
| `hr_tax_certificate_lines` | V489 | id, tenant_id, certificate_id, code, description, amount |
| `hr_tax_certificates` | V489 | id, tenant_id, tax_year, period, employee_id, certificate_number, certificate_type, version, status, employee_number, first_names, surname, id_number, tax_number, date_of_birth, employer_paye_ref, period_from, period_to, payslip_count, reason, supersedes_id, issued_by, issued_at, cancelled_by, cancelled_at, cancel_reason, released_by, released_at, passport_number |
| `hr_tax_rebates` | V22 | id, tax_year, rebate_type, amount |
| `hr_tax_settings` | V489 | tenant_id, paye_reference, sdl_reference, uif_reference, retirement_fund_type, updated_by, updated_at, contact_first_name, contact_surname, sic7_code |
| `hr_tax_tables` | V22 | id, tax_year, income_from, income_to, base_tax, marginal_rate |
| `hr_travel_election` | V1457 | tenant_id, employee_id, taxable_pct, set_by, set_at |
| `hr_travel_election_history` | V1457 | id, tenant_id, employee_id, old_pct, new_pct, reason, changed_by, changed_at |
| `hr_uif_declaration_settings` | V1464 | tenant_id, uif_reference, paye_number, contact_person, contact_phone, contact_email, set_by, set_at |
| `hr_uif_declaration_settings_history` | V1464 | id, tenant_id, old_values, new_values, reason, changed_by, changed_at |

## Accounting journal

| Table | Since | Columns |
| --- | --- | --- |
| `hr_gl_cost_centre_accounts` | V1462 | tenant_id, cost_centre_id, salaries_code, employer_cost_code, set_by, set_at |
| `hr_gl_cost_centre_accounts_history` | V1462 | id, tenant_id, cost_centre_id, old_values, new_values, reason, changed_by, changed_at |
| `hr_gl_posting` | V1458 | tenant_id, pay_run_id, journal_id, entry_number, total, posted_by, posted_at |
| `hr_gl_settings` | V1458 | tenant_id, enabled, salaries_code, employer_cost_code, paye_code, uif_code, sdl_code, net_pay_code, deductions_code, eti_code, set_by, set_at |
| `hr_gl_settings_history` | V1458 | id, tenant_id, old_values, new_values, reason, changed_by, changed_at |

## Reports, retention, misc

| Table | Since | Columns |
| --- | --- | --- |
| `hr_parental_pool_history` | V1468 | id, tenant_id, pool_id, employee_id, action, detail, reason, changed_by, changed_at |
| `hr_parental_pool_members` | V1468 | pool_id, tenant_id, employee_id, allocated_days, applied_days |
| `hr_parental_pools` | V1468 | id, tenant_id, label, total_days, status |
| `hr_reminders_sent` | V534 | tenant_id, sent_on, digest |
| `hr_retention_history` | V1453 | id, tenant_id, old_years, new_years, reason, set_by, set_at |
| `hr_retention_settings` | V1453 | tenant_id, retention_years, set_by, set_at |
| `hr_saved_report_shares` | V542 | id, report_id, tenant_id, user_id, shared_by, shared_at |
| `hr_saved_reports` | V531 | id, tenant_id, owner_id, name, kind, period, schedule, run_day, last_notified_on, OR, OR, email_reminder |
