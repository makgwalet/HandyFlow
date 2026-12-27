-- Row-level security for every table with a tenant_id, module by module. Nothing is refused by this migration: every module starts in REPORT.
--
-- A module is in one of four modes (table hf_rls_modules):
--   OFF     nothing is looked at.
--   REPORT  every row is still allowed. A row that would have been refused is noted (hf_rls_findings).
--   ON      a connection of one company sees and changes only that company. A connection that names no company is still allowed, and noted.
--   STRICT  a connection that names no company sees nothing.
--
-- Move a module with    SELECT hf_rls_set_mode('hr', 'ON');       It refuses while the findings say that something would break.
-- Undo at once with     UPDATE hf_rls_modules SET mode = 'OFF' WHERE module = 'hr';       No table is locked and nothing is restarted.
-- Read the state with   SELECT * FROM hf_rls_coverage WHERE NOT covered;                  Steps: docs/platform/ROW_LEVEL_SECURITY.md
--
-- ROLLBACK (data is not touched):
--   DO $$ DECLARE t text; BEGIN FOR t IN SELECT table_name FROM hf_rls_tables LOOP
--     EXECUTE format('DROP POLICY IF EXISTS hf_tenant_isolation ON %I', t); EXECUTE format('ALTER TABLE %I NO FORCE ROW LEVEL SECURITY', t);
--     EXECUTE format('ALTER TABLE %I DISABLE ROW LEVEL SECURITY', t); END LOOP; END $$;
--   DROP VIEW hf_rls_coverage; DROP FUNCTION hf_rls_set_mode(text, text, boolean), hf_rls_apply_all(), hf_rls_put(text), hf_rls_module_of(text), hf_rls_note(text), hf_rls_reports(text),
--     hf_rls_open(text), hf_rls_tenant(); DROP TABLE hf_rls_findings, hf_rls_app, hf_rls_tables, hf_rls_modules;
--   then run V866 again from "CREATE OR REPLACE FUNCTION hf_rls_strict" to its end.

CREATE TABLE hf_rls_modules (
    module      TEXT PRIMARY KEY,
    mode        TEXT NOT NULL DEFAULT 'REPORT' CHECK (mode IN ('OFF', 'REPORT', 'ON', 'STRICT')),
    wave        INT  NOT NULL DEFAULT 9,
    changed_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    changed_by  TEXT NOT NULL DEFAULT current_user
);

CREATE TABLE hf_rls_tables (
    table_name  TEXT PRIMARY KEY,
    module      TEXT NOT NULL REFERENCES hf_rls_modules,
    -- Rows without a company belong to everyone (platform catalogues). Everyone may read them, no company may change them.
    shared_rows BOOLEAN NOT NULL DEFAULT FALSE,
    -- Read before the company is known, to find out which company it is (a sign-in, a link in an email). Stays readable without a company, also in STRICT.
    -- Holds the rows it may show then: TRUE for a table of keys, or a condition such as "manage_token IS NOT NULL". For reading only.
    door        TEXT
);

-- What would break. Written by the application (RlsFindings), one row for each table and caller.
CREATE TABLE hf_rls_findings (
    kind        TEXT NOT NULL CHECK (kind IN ('NO_COMPANY', 'OTHER_COMPANY')),
    table_name  TEXT NOT NULL,
    caller      TEXT NOT NULL,
    seen        BIGINT NOT NULL DEFAULT 1,
    first_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    last_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (kind, table_name, caller)
);

-- Which database user the application signs in with, written by the application when it starts and every hour.
CREATE TABLE hf_rls_app (
    role_name   TEXT PRIMARY KEY,
    ignores_rls BOOLEAN NOT NULL,
    tells       BOOLEAN NOT NULL,
    seen_at     TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- The company this connection works for, or none. Text that is not a UUID makes the statement fail: closed, never open.
CREATE FUNCTION hf_rls_tenant() RETURNS UUID LANGUAGE sql STABLE PARALLEL SAFE AS
$$ SELECT NULLIF(current_setting('app.tenant_id', true), '')::uuid $$;

-- A named cross-company job, or a module that is switched off.
CREATE FUNCTION hf_rls_open(m TEXT) RETURNS BOOLEAN LANGUAGE sql STABLE PARALLEL SAFE AS
$$ SELECT CASE WHEN current_setting('app.rls_bypass', true) = 'on' THEN TRUE
               ELSE COALESCE((SELECT mode = 'OFF' FROM hf_rls_modules WHERE module = m), FALSE) END $$;

-- True where a foreign row is let through and noted.
CREATE FUNCTION hf_rls_reports(m TEXT) RETURNS BOOLEAN LANGUAGE sql STABLE PARALLEL SAFE AS
$$ SELECT COALESCE((SELECT mode = 'REPORT' OR (mode = 'ON' AND hf_rls_tenant() IS NULL) FROM hf_rls_modules WHERE module = m), FALSE) $$;

-- Remembers the table on the connection. The application reads it when the connection is used again, so a query costs no extra trip.
CREATE FUNCTION hf_rls_note(t TEXT) RETURNS BOOLEAN LANGUAGE plpgsql STABLE PARALLEL RESTRICTED AS $fn$
DECLARE seen TEXT := COALESCE(current_setting('app.rls_seen', true), ''); what TEXT;
BEGIN
    what := CASE WHEN hf_rls_tenant() IS NULL THEN 'NO_COMPANY:' ELSE 'OTHER_COMPANY:' END || t || ' ';
    IF position(what IN seen) = 0 AND length(seen) < 4000 THEN PERFORM set_config('app.rls_seen', seen || what, false); END IF;
    RETURN TRUE;
END $fn$;

-- The module of a table: as listed, or else the module most tables with the same first word belong to.
CREATE FUNCTION hf_rls_module_of(t TEXT) RETURNS TEXT LANGUAGE sql STABLE AS
$$ SELECT COALESCE((SELECT module FROM hf_rls_tables WHERE table_name = t),
                   (SELECT module FROM hf_rls_tables WHERE split_part(table_name, '_', 1) = split_part(t, '_', 1) GROUP BY module ORDER BY count(*) DESC, module LIMIT 1),
                   'platform') $$;

-- Puts the rule on one table. The comparison comes first and each (SELECT …) runs at most once a query, so a query that already filters on its company
-- pays for one setting and nothing else. STRICT leaves the noting out, which keeps parallel plans possible.
CREATE FUNCTION hf_rls_put(t TEXT) RETURNS VOID LANGUAGE plpgsql AS $fn$
DECLARE r hf_rls_tables; is_strict BOOLEAN; own TEXT; rd TEXT;
BEGIN
    SELECT * INTO STRICT r FROM hf_rls_tables WHERE table_name = t;
    SELECT mode = 'STRICT' INTO is_strict FROM hf_rls_modules WHERE module = r.module;
    own := format('tenant_id = (SELECT hf_rls_tenant()) OR (SELECT hf_rls_open(%L))', r.module);
    IF NOT is_strict THEN own := own || format(' OR ((SELECT hf_rls_reports(%L)) AND hf_rls_note(%L))', r.module, t); END IF;
    rd := CASE WHEN r.shared_rows THEN 'tenant_id IS NULL OR ' ELSE '' END || own
          || CASE WHEN r.door IS NOT NULL THEN format(' OR ((SELECT hf_rls_tenant()) IS NULL AND %s)', r.door) ELSE '' END;
    EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', t);
    EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY', t);
    IF EXISTS (SELECT 1 FROM pg_policy WHERE polrelid = quote_ident(t)::regclass AND polname = 'hf_tenant_isolation') THEN
        EXECUTE format('DROP POLICY hf_tenant_isolation ON %I', t);
    END IF;
    EXECUTE format('CREATE POLICY hf_tenant_isolation ON %I USING (%s) WITH CHECK (%s)', t, rd, own);
END $fn$;

-- Every table with a tenant_id gets a rule. Runs after every migration (db/migration/afterMigrate.sql), so a new table is never forgotten.
CREATE FUNCTION hf_rls_apply_all() RETURNS INTEGER LANGUAGE plpgsql AS $fn$
DECLARE t TEXT; n INTEGER := 0;
BEGIN
    DELETE FROM hf_rls_tables x WHERE to_regclass(quote_ident(x.table_name)) IS NULL;
    FOR t IN SELECT c.relname FROM pg_class c JOIN pg_attribute a ON a.attrelid = c.oid AND a.attname = 'tenant_id' AND NOT a.attisdropped
              WHERE c.relnamespace = current_schema()::regnamespace AND c.relkind IN ('r', 'p') AND NOT c.relispartition
                AND (NOT c.relrowsecurity OR NOT c.relforcerowsecurity
                     OR NOT EXISTS (SELECT 1 FROM hf_rls_tables x WHERE x.table_name = c.relname)
                     OR NOT EXISTS (SELECT 1 FROM pg_policy p WHERE p.polrelid = c.oid AND p.polname = 'hf_tenant_isolation'))
              ORDER BY c.relname LOOP
        INSERT INTO hf_rls_modules (module) VALUES (hf_rls_module_of(t)) ON CONFLICT DO NOTHING;
        INSERT INTO hf_rls_tables (table_name, module) VALUES (t, hf_rls_module_of(t)) ON CONFLICT DO NOTHING;
        PERFORM hf_rls_put(t);
        n := n + 1;
    END LOOP;
    RETURN n;
END $fn$;

-- V866 gave this name to the migrations of Security. It now covers every table, and returns how many it had to change.
CREATE OR REPLACE FUNCTION hf_rls_apply(prefix TEXT DEFAULT 'security\_') RETURNS INTEGER LANGUAGE sql AS $$ SELECT hf_rls_apply_all() $$;

-- Every table, also those that have no tenant_id, so that nothing is left out in silence.
DROP VIEW hf_rls_coverage;
CREATE VIEW hf_rls_coverage AS
SELECT c.relname::text AS table_name, x.module, m.mode, m.wave, a.attnum IS NOT NULL AS has_tenant_id, c.relrowsecurity AS rls_enabled, c.relforcerowsecurity AS rls_forced,
       p.oid IS NOT NULL AS has_policy, COALESCE(x.shared_rows, FALSE) AS shared_rows, x.door,
       a.attnum IS NULL OR (c.relrowsecurity AND c.relforcerowsecurity AND p.oid IS NOT NULL) AS covered,
       CASE WHEN a.attnum IS NULL THEN COALESCE('reached through ' || (SELECT string_agg(DISTINCT f.confrelid::regclass::text, ', ') FROM pg_constraint f
                 JOIN pg_attribute fa ON fa.attrelid = f.confrelid AND fa.attname = 'tenant_id' AND NOT fa.attisdropped
                WHERE f.conrelid = c.oid AND f.contype = 'f'), 'no link to a table with a company') END AS why_no_tenant_id
  FROM pg_class c
  LEFT JOIN pg_attribute a ON a.attrelid = c.oid AND a.attname = 'tenant_id' AND NOT a.attisdropped
  LEFT JOIN pg_policy p ON p.polrelid = c.oid AND p.polname = 'hf_tenant_isolation'
  LEFT JOIN hf_rls_tables x ON x.table_name = c.relname
  LEFT JOIN hf_rls_modules m ON m.module = x.module
 WHERE c.relnamespace = current_schema()::regnamespace AND c.relkind IN ('r', 'p') AND NOT c.relispartition;

-- The only way to move a module forward. It refuses while there is a reason to expect trouble; "force" is for a test database.
CREATE FUNCTION hf_rls_set_mode(m TEXT, to_mode TEXT, force BOOLEAN DEFAULT FALSE) RETURNS TEXT LANGUAGE plpgsql AS $fn$
DECLARE now_mode TEXT; since TIMESTAMPTZ; n INT; what TEXT; t TEXT;
BEGIN
    SELECT mode, changed_at INTO now_mode, since FROM hf_rls_modules WHERE module = m FOR UPDATE;
    IF now_mode IS NULL THEN RAISE EXCEPTION 'There is no module "%". See SELECT * FROM hf_rls_modules', m; END IF;
    IF to_mode IN ('ON', 'STRICT') AND NOT force THEN
        IF NOT EXISTS (SELECT 1 FROM hf_rls_app WHERE seen_at > now() - interval '2 hours') THEN
            RAISE EXCEPTION 'The application has not reported here in the last two hours, so nothing is known about it'; END IF;
        IF EXISTS (SELECT 1 FROM hf_rls_app WHERE seen_at > now() - interval '2 hours' AND (ignores_rls OR NOT tells)) THEN
            RAISE EXCEPTION 'The application signs in with a role that ignores row-level security, or does not name its company. Nothing would be protected and the findings say nothing. See docs/platform/ROW_LEVEL_SECURITY.md'; END IF;
        IF now_mode NOT IN (CASE to_mode WHEN 'ON' THEN 'REPORT' ELSE 'ON' END, to_mode) AND NOT (to_mode = 'ON' AND now_mode = 'STRICT') THEN
            RAISE EXCEPTION 'Go from REPORT to ON to STRICT. % is in %', m, now_mode; END IF;
        IF since > now() - interval '7 days' AND NOT (to_mode = 'ON' AND now_mode = 'STRICT') THEN
            RAISE EXCEPTION '% has been in % since %. Watch it for seven days first', m, now_mode, since::date; END IF;
        SELECT count(*), string_agg(f.kind || ' ' || f.table_name || ' by ' || f.caller, '; ' ORDER BY f.last_at DESC) INTO n, what FROM hf_rls_findings f JOIN hf_rls_tables x USING (table_name)
         WHERE x.module = m AND f.last_at > now() - interval '7 days' AND (f.kind = 'OTHER_COMPANY' OR to_mode = 'STRICT' AND x.door IS NULL);
        IF n > 0 THEN RAISE EXCEPTION '% would break % thing(s): %', to_mode, n, left(what, 900); END IF;
    END IF;
    UPDATE hf_rls_modules SET mode = to_mode, changed_at = now(), changed_by = current_user WHERE module = m;
    IF (now_mode = 'STRICT') <> (to_mode = 'STRICT') THEN
        PERFORM set_config('lock_timeout', '5s', true);   -- give up and change nothing rather than make everyone wait behind this
        FOR t IN SELECT table_name FROM hf_rls_tables WHERE module = m ORDER BY 1 LOOP PERFORM hf_rls_put(t); END LOOP;
    END IF;
    RETURN m || ': ' || now_mode || ' -> ' || to_mode;
END $fn$;

-- The names of V866 keep working. They speak about Security alone, as they did.
CREATE OR REPLACE FUNCTION hf_rls_strict() RETURNS BOOLEAN LANGUAGE sql STABLE AS $$ SELECT COALESCE((SELECT mode = 'STRICT' FROM hf_rls_modules WHERE module = 'security'), FALSE) $$;
CREATE OR REPLACE FUNCTION hf_rls_set_strict(on_off BOOLEAN) RETURNS VOID LANGUAGE sql AS $$ SELECT hf_rls_set_mode('security', CASE WHEN on_off THEN 'STRICT' ELSE 'ON' END) $$;

CREATE TEMP TABLE l (module TEXT, names TEXT) ON COMMIT DROP;
INSERT INTO l VALUES
    ('accountant', 'acc_attention_snapshots acc_billing_rates acc_billing_settings acc_branches acc_client_assignments acc_client_contacts
     acc_client_groups acc_client_lifecycle acc_client_lifecycle_events acc_client_links acc_client_notes acc_clients
     acc_coa_accounts acc_document_requests acc_engagement_events acc_engagement_letters acc_engagements
     acc_fee_note_credit_sequences acc_fee_note_credits acc_fee_note_reminders acc_fee_note_sequences acc_fee_notes
     acc_fica_document_events acc_fica_documents acc_fica_person_checks acc_fica_profile_events acc_fica_profiles
     acc_fica_settings acc_onboarding_items acc_payments_received acc_period_events acc_periods acc_portal_access_grants
     acc_practice_letters acc_risk_assessments acc_risk_rule_events acc_risk_rule_sets acc_risk_settings acc_service_runs
     acc_service_schedules acc_tax_deadlines acc_tax_document_sequences acc_tax_documents acc_tax_rule_events acc_tax_rule_sets
     acc_tcs_records acc_time_entries acc_usage_snapshots acc_workpaper_audit acc_workpaper_files acc_workpaper_folders
     accountant_profiles prac_bank_recons prac_coa_accounts prac_fixed_assets prac_journal_lines prac_journals prac_periods'),
    ('accounting', 'acc_accounts acc_asset_register acc_bank_accounts acc_bank_reconciliations acc_bank_rules acc_bank_transactions acc_budget_lines
     acc_budgets acc_close_confirmations acc_cost_centre_tag_log acc_cost_centres acc_depreciation_lines acc_depreciation_runs
     acc_forecast_items acc_journal_attachments acc_journal_entries acc_journal_lines acc_journal_sequences acc_lock_date_events
     acc_lock_dates acc_posting_failures acc_recurring_journal_runs acc_recurring_journals acc_settings acc_tag_rules
     acc_vat_periods audit_pack_runs entity_group_account_map entity_group_members invoice_ledger_repair_approvals'),
    ('admin', 'admin_discount_redemptions admin_impersonation_sessions admin_notifications admin_onboarding_sessions billing_unbilled_periods
     platform_inbox_access_log platform_incident_notes platform_incident_state tenant_module_subscriptions'),
    ('agriculture', 'ag_animal_tag_history ag_animals ag_area_outlines ag_breeding_records ag_budget_lines ag_budgets ag_cost_entries ag_crop_cycles
     ag_crop_types ag_enterprises ag_farm_access ag_farm_boundaries ag_farm_scope ag_farms ag_feed_records ag_finance_settings
     ag_group_count_log ag_groups ag_harvest_records ag_health_events ag_input_applications ag_inventory_items ag_job_card_items
     ag_job_card_time ag_job_cards ag_mortality_records ag_movement_records ag_production_areas ag_sales_allocations
     ag_scouting_records ag_seasons ag_species ag_stock_movements ag_weight_records'),
    ('ap', 'ap_bill_payments ap_bills ap_credit_allocations ap_credit_notes ap_eft_batches ap_recurring_bill_templates ap_supplier_banking'),
    ('apikeys', 'platform_api_key_access platform_api_key_events platform_api_keys'),
    ('approvals', 'approval_delegations approval_requests approval_rules'),
    ('auditor', 'audit_evidence_request_comments audit_evidence_request_rounds audit_evidence_requests audit_firm_requests audit_queries
     audit_query_messages audit_shares auditor_access_grants external_audit_engagements'),
    ('auditpractice', 'ap_access_log ap_account_map ap_alert_log ap_check_history ap_check_items ap_client_contacts ap_client_entities
     ap_client_link_events ap_client_links ap_client_profile ap_client_releases ap_clients ap_code_attempts
     ap_communication_point_events ap_communication_points ap_communications ap_confirmation_links ap_confirmation_responses
     ap_confirmations ap_engagement_acceptance ap_engagement_budget ap_engagement_history ap_engagement_letters
     ap_engagement_profile ap_engagement_programmes ap_engagement_team ap_engagements ap_eqr_points ap_eqr_signoffs ap_evidence
     ap_evidence_files ap_file_assembly ap_file_assembly_history ap_firms ap_flux_explanations ap_flux_settings ap_fs_lines
     ap_group_component_history ap_group_components ap_independence ap_irregularities ap_irregularity_history ap_joint_allocations
     ap_joint_audits ap_joint_crossreviews ap_joint_differences ap_joint_firms ap_journal_imports ap_journal_lines
     ap_journal_number_counters ap_materiality ap_members ap_method_procedures ap_method_templates ap_method_versions
     ap_misstatement_history ap_misstatements ap_offices ap_pbc_history ap_pbc_items ap_post_assembly_changes ap_programme_steps
     ap_qm_checks ap_qm_deficiencies ap_qm_history ap_qm_responses ap_qm_risks ap_reports ap_representations ap_review_notes
     ap_risk_history ap_risks ap_sample_items ap_samples ap_security_incident_events ap_security_incidents ap_tb_lines
     ap_tb_snapshots ap_tick_marks ap_tieouts ap_time_entries ap_transparency_reports ap_workpapers'),
    ('billing', 'admin_tenant_invoices billing_changes billing_credit_notes billing_invoices billing_meter_readings billing_payments billing_quotes
     module_subscriptions subscription_events subscriptions tenant_modules'),
    ('bookingagency', 'booka_access_log booka_agency_clients booka_agency_profiles booka_bookings booka_client_privacy booka_closures booka_credit_moves
     booka_credit_notes booka_interactions booka_invoice_lines booka_invoices booka_messages booka_offerings booka_payments
     booka_portal_access_grants booka_resource_hours booka_resources booka_rulebooks'),
    ('bookings', 'booking_availability booking_blocks booking_email_settings booking_money_settings booking_number_seq booking_online_settings
     booking_privacy_log booking_privacy_settings booking_rooms booking_services booking_staff bookings'),
    ('bookkeeping', 'bk_accounts bk_bank_accounts bk_bank_rules bk_bank_transactions bk_client_assignments bk_client_queries bk_client_query_files
     bk_client_year_ends bk_clients bk_compliance_done bk_compliance_items bk_entitlement_settings bk_handovers bk_invoices
     bk_journal_entries bk_period_events bk_periods bk_portal_access_grants bk_profiles bk_reconciliations bk_service_agreements
     bk_settings bk_statement_imports bk_time_entries'),
    ('catalogue', 'catalogue_attribute_definitions catalogue_audit_events catalogue_bundle_components catalogue_categories catalogue_channels
     catalogue_import_jobs catalogue_item_approvals catalogue_item_attribute_values catalogue_item_barcodes
     catalogue_item_channels catalogue_item_media catalogue_item_packs catalogue_items catalogue_price_changes
     catalogue_price_lists catalogue_settings catalogue_units catalogue_variant_options'),
    ('clinic', 'clinic_access_log clinic_ai_settings clinic_appointments clinic_break_glass_audit clinic_break_glass_sessions
     clinic_claim_adjustments clinic_claim_payment_reversals clinic_claim_scheme_payments clinic_claims clinic_closures
     clinic_consultation_addenda clinic_consultation_edits clinic_consultation_overrides clinic_consultation_transitions
     clinic_consultations clinic_content_audit clinic_credit_note_requests clinic_credit_notes clinic_document_counters
     clinic_document_deliveries clinic_growth_reference_sets clinic_issued_documents clinic_lab_results clinic_letter_templates
     clinic_letterheads clinic_medical_aids clinic_medication_catalogue clinic_money_posting clinic_observations
     clinic_patient_allergies clinic_patient_conditions clinic_patient_consents clinic_patient_corrections clinic_patient_counters
     clinic_patient_documents clinic_patient_family_history clinic_patient_medications clinic_patient_merges clinic_patient_notes
     clinic_patient_profile clinic_patient_refund_parts clinic_patient_refunds clinic_patient_social_history clinic_patients
     clinic_payment_allocations clinic_payments clinic_practitioner_time_off clinic_practitioner_working_hours
     clinic_practitioners clinic_prescription_fills clinic_prescriptions clinic_procedure_catalogue clinic_question_group
     clinic_recall_actions clinic_red_flag_review clinic_restricted_records clinic_rooms clinic_tasks clinic_visit_mapping_audit
     clinic_visit_type_group clinic_visit_type_stage clinic_waitlist_entries'),
    ('collectionsagency', 'collagency_bank_imports collagency_bank_lines collagency_clients collagency_collectors collagency_commission_invoices
     collagency_contact_logs collagency_contact_rules collagency_debtor_accounts collagency_dispute_settings collagency_disputes
     collagency_entitlement_settings collagency_mandates collagency_payment_plans collagency_placement_batches
     collagency_portal_access_grants collagency_prescription_events collagency_prescription_settings collagency_profile
     collagency_refund_requests collagency_remittance_requests collagency_strategies collagency_strategy_done
     collagency_strategy_steps collagency_trust_settings collagency_trust_transactions'),
    ('complianceservices', 'client_compliance_deadlines client_compliance_document_events client_compliance_documents client_compliance_registrations
     client_compliance_requirements client_tender_approvals client_tender_personnel client_tender_pricing
     client_tender_pricing_lines client_tender_requirements client_tender_submission_snapshots client_tenders
     compliance_agreement_lines compliance_agreement_settings compliance_agreements compliance_approval_rules
     compliance_approval_settings compliance_assessment_evidence compliance_assessment_items compliance_assessment_weights
     compliance_assessments compliance_billing_events compliance_case_events compliance_case_steps compliance_cases
     compliance_client_field_sources compliance_client_obligation_history compliance_client_obligations compliance_client_parties
     compliance_client_sites compliance_cost_rates compliance_document_requests compliance_import_batches compliance_import_rows
     compliance_obligation_conditions compliance_obligation_evidence compliance_obligation_versions compliance_obligations
     compliance_portal_grants compliance_portal_messages compliance_portal_queries compliance_price_book_lines
     compliance_price_book_rates compliance_price_book_versions compliance_provider_accreditations compliance_provider_assignments
     compliance_provider_deliverables compliance_provider_services compliance_providers compliance_quote_adjustments
     compliance_quote_lines compliance_quotes compliance_reg_change_obligations compliance_reg_changes compliance_reg_impacts
     compliance_reg_sources compliance_reminder_log compliance_reminder_recipients compliance_reminder_settings
     compliance_review_items compliance_review_template_items compliance_review_templates compliance_reviews
     compliance_service_clients compliance_service_definitions compliance_service_items compliance_service_versions
     compliance_sms_consents compliance_sms_log compliance_sms_settings compliance_time_entries compliance_usage_snapshots'),
    ('compliancetender', 'compliance_deadlines compliance_documents compliance_registrations compliance_requirements tender_approvals tender_lookup_values
     tender_package_drafts tender_package_files tender_packages tender_personnel tender_pricing tender_pricing_lines tender_rates
     tender_requirements tender_submission_profiles tender_submission_snapshots tender_submissions tenders'),
    ('contracting', 'contract_access contract_approval_events contract_approval_policies contract_approvals contract_approver_absences
     contract_attachments contract_authority_events contract_authority_grants contract_authority_settings
     contract_change_proposals contract_clause_usage contract_clauses contract_closure_days contract_comments
     contract_email_outbox contract_escalation_settings contract_feature_overrides contract_negotiation_comments
     contract_negotiation_events contract_negotiation_links contract_negotiation_proposals contract_negotiation_sessions
     contract_negotiations contract_number_sequences contract_obligations contract_parties contract_renewal_decisions
     contract_risk_assessments contract_risk_rules contract_signatures contract_signing_tokens contract_template_legal_reviews
     contract_templates contract_usage contract_versions contract_withdrawals contracts'),
    ('controls', 'control_exceptions'),
    ('creative', 'cre_asset_versions cre_assets cre_deliverables cre_delivery_items cre_delivery_packages cre_enquiries cre_freelancer_documents
     cre_freelancer_entries cre_freelancers cre_job_briefs cre_job_costs cre_job_portals cre_job_templates cre_jobs cre_milestones
     cre_proof_approvers cre_proof_comments cre_proofs cre_retainer_periods cre_retainers cre_revisions cre_scope_changes
     cre_tasks cre_template_items cre_time_entries'),
    ('crm', 'contacts crm_audit_events crm_campaign_members crm_campaigns crm_capture_keys crm_custom_fields crm_journey_runs crm_journey_steps
     crm_opportunities crm_report_schedules crm_routing_rules crm_sales_targets crm_scoring_rules crm_segments
     crm_webhook_deliveries crm_webhook_outbox crm_webhooks crm_workflow_runs crm_workflows customer_activities
     customer_communications customer_consent customer_duplicate_dismissals customer_followups customer_import_jobs customers'),
    ('debtcollection', 'dc_strategies dc_strategy_applications dc_strategy_steps debtcollection_allocation_rules debtcollection_allocation_settings
     debtcollection_case_audit_events debtcollection_case_controls debtcollection_cases debtcollection_collector_profiles
     debtcollection_communication_opt_outs debtcollection_communication_templates debtcollection_communications
     debtcollection_contact_logs debtcollection_disputes debtcollection_exposure_snapshots debtcollection_fee_rules
     debtcollection_legal_events debtcollection_legal_handovers debtcollection_legal_notices debtcollection_payment_plans
     debtcollection_prescription_events debtcollection_prescription_settings debtcollection_ptp_events debtcollection_ptp_receipts
     debtcollection_ptps debtcollection_recovery_entries debtcollection_settlement_offers debtcollection_team_members
     debtcollection_teams debtcollection_webhook_delivery_logs debtcollection_webhook_endpoints debtcollection_webhook_suspense
     debtcollection_work_item_events debtcollection_work_items debtcollection_write_off_requests'),
    ('desk', 'desk_attachments desk_automation_rules desk_automation_runs desk_business_calendar desk_catalogue_items desk_categories
     desk_comments desk_confidential_access_log desk_csat desk_escalation_rules desk_holidays desk_kb_articles
     desk_priority_matrix desk_record_counters desk_record_tickets desk_record_updates desk_records desk_reopen_events
     desk_settings desk_sla_events desk_sla_policies desk_team_members desk_teams desk_ticket_access desk_ticket_counters
     desk_tickets'),
    ('documents', 'document_disposal_batches document_retention_items document_retention_policies document_store_objects document_versions documents'),
    ('earthmoving', 'earthmoving_alert_deliveries earthmoving_alert_recipients earthmoving_alert_rules earthmoving_alerts earthmoving_assets
     earthmoving_billing_runs earthmoving_checklist_questions earthmoving_checklist_versions earthmoving_contract_rates
     earthmoving_counters earthmoving_deployments earthmoving_disposal_requests earthmoving_field_submissions
     earthmoving_hire_charges earthmoving_incidents earthmoving_inspection_items earthmoving_inspections earthmoving_maintenance
     earthmoving_maintenance_plans earthmoving_meter_disputes earthmoving_meter_readings earthmoving_operator_logs
     earthmoving_permission_revoked earthmoving_settings earthmoving_sites earthmoving_status_events
     earthmoving_telematics_devices earthmoving_telematics_readings earthmoving_work_order_lines earthmoving_work_orders'),
    ('events', 'event_audit_log event_budget_lines event_budgets event_check_ins event_checklist_items event_commitments event_contacts
     event_cost_entries event_guests event_incident_notes event_incidents event_payments event_refunds event_sessions event_staff
     event_ticket_tiers event_vendors event_waitlist events'),
    ('evidence', 'evidence'),
    ('expenses', 'expense_claims expense_policies expense_reimbursement_batch_items expense_reimbursement_batches'),
    ('facilities', 'facility_approval_limits facility_assets facility_audit_log facility_compliance_certificates facility_corrective_actions
     facility_goods_receipt_lines facility_goods_receipts facility_inspection_schedules facility_inspection_templates
     facility_inspections facility_ppm_schedules facility_purchase_order_lines facility_purchase_orders facility_site_access
     facility_sites facility_stock_items facility_stock_levels facility_stock_movements facility_stores facility_sync_ops
     facility_technician_licences facility_technicians facility_vendor_documents facility_vendor_invoices facility_vendors
     facility_work_order_cost_lines facility_work_orders'),
    ('facilitiesmanagement', 'fm_assets fm_audit_log fm_business_calendars fm_client_access fm_clients fm_credit_notes fm_invoice_payments fm_invoices
     fm_portal_access_grants fm_ppm_schedules fm_profiles fm_quote_lines fm_quotes fm_service_agreements fm_sites fm_sync_ops
     fm_technicians fm_vendor_documents fm_vendors fm_work_order_cost_lines fm_work_orders'),
    ('fleet', 'fleet_accident_counters fleet_accident_evidence fleet_accidents fleet_asset_attachments fleet_asset_meter_readings
     fleet_asset_profiles fleet_attachment_assignments fleet_batteries fleet_battery_installations fleet_battery_tests
     fleet_driver_documents fleet_driver_score_settings fleet_drivers fleet_fines fleet_fuel_fillups fleet_geofences
     fleet_inspection_photos fleet_inspection_templates fleet_inspections fleet_issues fleet_logbook_issues
     fleet_odometer_corrections fleet_services fleet_technicians fleet_telematics_devices fleet_telematics_events
     fleet_telematics_ingest_keys fleet_telematics_positions fleet_telematics_settings fleet_trip_suggestions fleet_trips
     fleet_tyre_fitments fleet_tyre_measurements fleet_tyre_retreads fleet_tyres fleet_vehicle_disposals fleet_vehicle_documents
     fleet_vehicle_fuel_settings fleet_vehicle_insurance fleet_vehicle_last_positions fleet_vehicle_lifecycle_events
     fleet_vehicle_lifecycle_evidence fleet_vehicle_theft_reports fleet_vehicle_write_offs fleet_vehicles
     fleet_work_order_attachments fleet_work_order_counters fleet_work_orders'),
    ('fuel', 'fuel_alert_recipients fuel_alert_topic_settings fuel_arrival_check_releases fuel_arrival_checks fuel_automation_log
     fuel_automation_rules fuel_changeover_rules fuel_compartment_cleanings fuel_compartment_products fuel_compliance_evidence
     fuel_compliance_items fuel_compliance_reminders fuel_compliance_renewals fuel_contract_prices fuel_contracts
     fuel_customer_accounts fuel_customer_sites fuel_deliveries fuel_delivery_compartments fuel_delivery_evidence
     fuel_delivery_exceptions fuel_delivery_variances fuel_depot_supply_shares fuel_depots fuel_dip_readings
     fuel_dispatch_receipt_matches fuel_dispatches fuel_division_activations fuel_eligibility_overrides fuel_enforcement
     fuel_enforcement_observations fuel_enquiries fuel_enquiry_sequences fuel_gauge_readings fuel_import_auto_accept
     fuel_import_keys fuel_import_pump_aliases fuel_import_tank_aliases fuel_invoice_attempts fuel_legal_entities
     fuel_load_returns fuel_offline_conflicts fuel_operating_profiles fuel_order_acceptances fuel_order_revisions
     fuel_order_sequences fuel_po_sequences fuel_pod_exceptions fuel_portal_access_grants fuel_pos_imports fuel_pos_transactions
     fuel_prices fuel_pumps fuel_purchase_orders fuel_purchase_requisitions fuel_push_events fuel_push_preferences
     fuel_push_tokens fuel_receipt_freight_adjustments fuel_receipt_sequences fuel_receipts fuel_requisition_sequences
     fuel_reservations fuel_route_cost_entries fuel_routes fuel_sales_orders fuel_settings fuel_shift_adjustments
     fuel_shift_auto_accept_log fuel_shift_readings fuel_shift_sequences fuel_shift_variance_policy fuel_shifts
     fuel_site_access_rules fuel_site_approved_tankers fuel_site_driver_approvals fuel_stock_adjustment_requests
     fuel_stock_movements fuel_supplier_bank_accounts fuel_supplier_invoice_receipts fuel_supplier_invoices fuel_suppliers
     fuel_tanker_compartments fuel_tankers fuel_tanks fuel_tolerance_overrides fuel_transfers fuel_truck_stop_bays
     fuel_truck_stop_offerings fuel_truck_stop_parking_settings fuel_truck_stop_reservations fuel_truck_stop_stay_requests
     fuel_truck_stop_stays fuel_truck_stop_tab_lines fuel_truck_stop_tabs fuel_user_scopes'),
    ('hr', 'hr_attendance_entries hr_attendance_log hr_career_events hr_cost_centres hr_deduction_events hr_deduction_takes hr_deductions
     hr_emp201 hr_employee_access_review hr_employee_assignment hr_employee_assignment_history hr_employee_audit
     hr_employee_benefits hr_employee_changes hr_employee_drafts hr_employee_portal_access_grants hr_employee_relatives
     hr_employee_schedules hr_employees hr_er_cases hr_er_charges hr_er_counters hr_er_events hr_er_policy hr_er_steps
     hr_gl_cost_centre_accounts hr_gl_cost_centre_accounts_history hr_gl_posting hr_gl_settings hr_gl_settings_history
     hr_leave_balances hr_leave_entitlement_company hr_leave_entitlement_employee hr_leave_entitlement_history hr_leave_ledger
     hr_leave_pay_rule_history hr_leave_pay_rules hr_leave_policy hr_leave_requests hr_leave_settings hr_letter_counters
     hr_letter_events hr_letter_templates hr_letters hr_medical_scheme_memberships hr_onboarding_tasks hr_onboarding_templates
     hr_onboardings hr_overtime_claims hr_parental_pool_history hr_parental_pool_members hr_parental_pools hr_pay_adjustments
     hr_pay_groups hr_pay_run_events hr_pay_run_payments hr_pay_run_scope hr_pay_run_warnings hr_pay_runs hr_payroll_access_review
     hr_payroll_settings hr_payslip_delivery_settings hr_payslip_delivery_settings_history hr_payslip_email_log hr_payslip_notes
     hr_payslips hr_perf_checkins hr_perf_cycles hr_perf_events hr_perf_feedback hr_perf_goals hr_perf_plans hr_perf_reviews
     hr_recurring_earning_events hr_recurring_earnings hr_reminders_sent hr_retention_history hr_retention_settings
     hr_run_cost_centre hr_saved_report_shares hr_saved_reports hr_status_change_requests hr_tax_certificate_lines
     hr_tax_certificates hr_tax_settings hr_termination_requests hr_travel_election hr_travel_election_history
     hr_uif_declaration_settings hr_uif_declaration_settings_history hr_work_schedules'),
    ('identity', 'access_audit_events access_conversion_checks assignment_scopes email_verification_tokens legal_acceptances login_lockout_settings
     login_lockout_settings_history login_lockouts marketing_consents mfa_challenges onboarding_items org_units
     password_reset_tokens people_import_jobs refresh_tokens role_assignments roles tenant_email_signature tenant_numbering_config
     tenant_role_template_seeds tenant_sso_break_glass tenant_sso_settings tenant_ui_preferences tenants user_invitations user_mfa
     user_ui_preferences users'),
    ('insurance', 'ins_approvals ins_asset_exclusions ins_broker_links ins_certificates ins_claim_assets ins_claim_counters ins_claim_documents
     ins_claim_events ins_claims ins_policies ins_policy_contacts ins_policy_documents ins_policy_events ins_policy_items
     ins_premium_instalments ins_premium_releases ins_settings ins_sum_reviews ins_user_entity_scope ins_user_scope'),
    ('insurancebrokerage', 'insbrok_advice_records insbrok_claims insbrok_clawbacks insbrok_client_comms insbrok_client_contacts insbrok_client_fees
     insbrok_client_group_members insbrok_client_groups insbrok_client_labels insbrok_client_links insbrok_client_onboarding
     insbrok_client_segments insbrok_clients insbrok_commission_agreements insbrok_commission_credit_notes
     insbrok_commission_invoices insbrok_commission_payments insbrok_complaints insbrok_endorsements insbrok_expected_commissions
     insbrok_governance_settings insbrok_history insbrok_insurers insbrok_leads insbrok_onboarding_decisions
     insbrok_onboarding_items insbrok_onboarding_templates insbrok_policies insbrok_policy_documents insbrok_policy_splits
     insbrok_products insbrok_quote_comparisons insbrok_quote_requests insbrok_quotes insbrok_renewal_outcomes
     insbrok_representatives insbrok_settings insbrok_statement_lines insbrok_statements insbrok_training insbrok_user_branches'),
    ('internalaudit', 'audit_access_settings audit_action_extensions audit_action_plans audit_ai_requests audit_ai_settings audit_annual_plans
     audit_assurance_providers audit_auditor_capacity audit_committee_decisions audit_committee_meetings audit_committee_minutes
     audit_committee_pack_items audit_committee_responses audit_control_tests audit_controls audit_dashboard_snapshots
     audit_disposal_decisions audit_document_cleanup_gates audit_document_migration_items audit_engagement_assignments
     audit_engagement_declarations audit_engagement_methodology audit_engagement_methodology_checks audit_engagement_scope
     audit_engagement_specific_materiality audit_engagement_start_requests audit_engagements audit_entitlement_settings
     audit_exceptions audit_finding_responses audit_findings audit_followup_items audit_followup_links audit_import_batches
     audit_import_rows audit_investigation_evidence audit_investigation_log audit_investigation_members audit_investigations
     audit_legal_holds audit_methodology_evidence audit_methodology_items audit_methodology_step_links audit_methodology_versions
     audit_monitor_alerts audit_monitoring_custom_rules audit_monitoring_settings audit_plan_allocations
     audit_plan_change_requests audit_plan_changes audit_plan_entries audit_plan_entry_effort audit_plan_versions
     audit_programme_steps audit_quality_checks audit_quality_reviews audit_report_amendments audit_report_fact_items
     audit_report_people audit_report_sections audit_reports audit_retention_settings audit_review_notes audit_risk_acceptances
     audit_risk_assessments audit_risk_controls audit_risk_override_requests audit_risks audit_sample_items audit_sampling_plans
     audit_settings audit_strategies audit_strategy_coverage audit_tests audit_time_entries audit_universe_entity_links
     audit_universe_entries audit_usage_limits audit_workpaper_access_log audit_workpaper_files audit_workpaper_folders
     audit_workpaper_links'),
    ('invoicing', 'credit_notes customer_receipts customer_refunds inv_approval_settings inv_attachment inv_billing_run inv_branch inv_branch_user
     inv_credit_note_lines inv_currency_rate inv_custom_field inv_custom_value inv_customer_price_list inv_customer_terms
     inv_document_defaults inv_email_bounces inv_email_outbox inv_invoice_approval inv_opening_import inv_opening_invoice
     inv_quote_billing inv_recurring_escalations inv_reminder_opt_out inv_reminder_settings inv_retainer_overage inv_sms_outbox
     inv_sms_settings inv_statement_sent invoice_line_items invoice_write_off_settings invoice_write_offs invoices
     invoicing_vat_settings quote_line_items quotes receipt_allocations recurring_invoice_queue tenant_number_sequences'),
    ('legalcompliance', 'legalcompliance_applicability_assessments legalcompliance_attestation_campaigns legalcompliance_attestations
     legalcompliance_audit_findings legalcompliance_audits legalcompliance_bc_plans legalcompliance_bc_processes
     legalcompliance_bc_tests legalcompliance_capas legalcompliance_coi_declarations legalcompliance_committee_charter_rules
     legalcompliance_committee_meetings legalcompliance_committee_members legalcompliance_committee_resolutions
     legalcompliance_committees legalcompliance_control_tests legalcompliance_controls legalcompliance_custom_reports
     legalcompliance_debt_handover_links legalcompliance_declaration_campaigns legalcompliance_declaration_returns
     legalcompliance_dsar_requests legalcompliance_esg_metrics legalcompliance_esg_readings legalcompliance_fica_beneficial_owners
     legalcompliance_fica_escalations legalcompliance_fica_parties legalcompliance_fica_profiles legalcompliance_filings
     legalcompliance_findings legalcompliance_gift_entries legalcompliance_grc_links legalcompliance_incidents
     legalcompliance_licence_conditions legalcompliance_licences legalcompliance_litigation_matters legalcompliance_org_profiles
     legalcompliance_paia_requests legalcompliance_pias legalcompliance_policies legalcompliance_policy_versions
     legalcompliance_popia_activities legalcompliance_posture_snapshots legalcompliance_provider_assignments
     legalcompliance_provider_clients legalcompliance_provider_reviews legalcompliance_provider_submissions
     legalcompliance_proxy_appointments legalcompliance_proxy_votes legalcompliance_regulatory_changes
     legalcompliance_regulatory_events legalcompliance_regulatory_impacts legalcompliance_regulatory_instruments
     legalcompliance_regulatory_obligations legalcompliance_regulatory_requirements legalcompliance_regulatory_versions
     legalcompliance_report_schedules legalcompliance_resolution_ballots legalcompliance_resolution_votes
     legalcompliance_risk_assessments legalcompliance_risk_settings legalcompliance_risks legalcompliance_third_parties
     legalcompliance_third_party_items legalcompliance_watch_items legalcompliance_watch_sources
     legalcompliance_written_resolutions legalcompliance_written_responses'),
    ('legalpractice', 'lp_attorneys lp_clients lp_conflict_check_hits lp_conflict_check_subjects lp_conflict_checks lp_court_calendar_entries
     lp_court_orders lp_deadline_computations lp_deadline_rules lp_disbursements lp_document_events lp_document_versions
     lp_documents lp_ethical_walls lp_hearings lp_invoices lp_kyc_items lp_kyc_parties lp_kyc_profiles lp_kyc_setting_changes
     lp_litigation_cases lp_litigation_events lp_matter_key_dates lp_matter_parties lp_matters lp_portal_access_grants lp_profiles
     lp_retainer_agreements lp_task_events lp_tasks lp_time_entries lp_trust_payment_requests lp_trust_recon_items
     lp_trust_reconciliations lp_trust_setting_changes lp_trust_transactions lp_wall_denials lp_workflow_runs lp_workflow_steps
     lp_workflow_templates'),
    ('marketing', 'mkt_campaign_contacts mkt_campaign_versions mkt_campaigns mkt_consent_evidence mkt_contact_preferences mkt_contact_topic_prefs
     mkt_content_blocks mkt_conversions mkt_delivery_events mkt_forms mkt_journey_enrollments mkt_journey_step_log mkt_journeys
     mkt_link_clicks mkt_optin_requests mkt_segment_members mkt_segments mkt_send_queue mkt_settings mkt_suppression_entries
     mkt_templates mkt_topics'),
    ('notifications', 'notification_preferences notifications'),
    ('organisation', 'business_units entity_relationships entity_status_history entity_user_assignments legal_entities organisation_entity_relationships
     organisations'),
    ('paymentevents', 'payment_event_endpoints payment_events'),
    ('payments', 'payment_methods payment_refunds payment_reviews payment_transactions'),
    ('payrollbureau', 'pay_bank_file_downloads pay_bank_files pay_bureau_profiles pay_certificate_releases pay_client_charges pay_client_designs
     pay_client_notifications pay_clients pay_components pay_correction_instalments pay_corrections pay_deadlines
     pay_emp201_eti_lines pay_emp201_returns pay_employee_access pay_employee_change_requests pay_employee_components
     pay_employee_documents pay_employees pay_fee_notes pay_groups pay_input_lines pay_input_periods pay_leave_adjustments
     pay_leave_requests pay_leave_types pay_payment_returns pay_payments pay_payslip_deliveries pay_payslip_lines pay_payslips
     pay_portal_access_grants pay_run_exceptions pay_run_items pay_runs pay_sars_evidence pay_sars_evidence_files'),
    ('platform', 'contracting_fallback_removal_report contracting_permission_migration_log'),
    ('pos', 'pos_card_adjustments pos_card_entries pos_card_settings pos_card_slip_counters pos_card_slips pos_cards pos_cash_movements
     pos_cash_sessions pos_layby_items pos_layby_payments pos_laybys pos_loyalty_entries pos_loyalty_members pos_loyalty_settings
     pos_number_counters pos_offline_devices pos_offline_log pos_offline_settings pos_payments pos_promotion_items pos_promotions
     pos_purchase_order_items pos_purchase_orders pos_receipts pos_settings pos_settings_audit pos_stock_adjustments
     pos_stock_items pos_stock_movements pos_tills pos_transaction_items pos_transactions'),
    ('projects', 'change_order_cost_lines change_order_revisions change_order_tasks change_orders pm_counters pm_notification_sent
     pm_notification_settings project_action_items project_activity project_baseline_revisions project_budget_lines
     project_budget_revisions project_claim_lines project_claims project_contract_lines project_cost_entries
     project_document_links project_document_reviews project_documents project_issues project_member_events project_members
     project_monthly_snapshots project_phases project_portal_grants project_portal_requests project_portal_uploads
     project_resources project_rfi_events project_rfis project_risks project_safety_actions project_safety_incidents
     project_settings project_site_inductions project_status_history project_subcontract_claim_lines project_subcontract_claims
     project_subcontract_contra_charges project_subcontract_order_lines project_subcontract_orders project_subcontract_packages
     project_subcontract_retention_releases project_tasks project_toolbox_talks project_transmittals project_work_permits projects
     projects_entitlement_settings site_diaries snag_items task_dependencies time_entries'),
    ('property', 'billing_runs deposit_deductions deposit_rates deposit_settlements lease_allocations lease_collection_handovers lease_documents
     lease_escalation_steps lease_messages lease_notices lease_payments lease_recurring_charges lease_requests lease_signers
     lease_signing_events lease_status_history lease_terms lease_transactions leases maintenance_job_portal_events
     maintenance_jobs maintenance_requests prop_owner_portal_grants prop_portal_access_grants properties
     property_application_checks property_applications property_approvals property_auditor_links property_auditor_views
     property_bank_imports property_bank_lines property_consents property_contractors property_cost_pool property_cpi_rates
     property_data_exports property_debit_orders property_gl_repost_items property_gl_repost_runs property_governance_settings
     property_inspection_items property_inspections property_listings property_media property_meter_readings property_meters
     property_owner_bank_changes property_owner_expenses property_owner_gl property_owner_gl_backfill_items
     property_owner_gl_backfill_runs property_owner_gl_posts property_owner_mandates property_owner_statements property_owners
     property_recovery_lines property_recovery_runs property_scheme_budgets property_scheme_charges property_scheme_members
     property_scheme_receipts property_schemes property_screenings property_settings property_trust_rec_items property_trust_recs
     property_turnover property_units property_user_scope property_utility_bills property_utility_tariffs'),
    ('recruiter', 'rec_applicant_tags rec_applicants rec_applications rec_audit_log rec_client_contacts rec_clients rec_diversity rec_interviews
     rec_job_costs rec_job_interview_rounds rec_job_versions rec_jobs rec_offer_revisions rec_outbox rec_retention_log
     rec_screening_answers rec_screening_questions rec_settings rec_talent_pools rec_verifications'),
    ('recruitmentagency', 'reca_agency_clients reca_agency_profiles reca_applications reca_assessments reca_candidate_consents
     reca_candidate_erasure_requests reca_candidate_messages reca_candidate_portal_grants reca_candidates reca_client_agreements
     reca_client_contacts reca_client_feedback reca_client_interactions reca_credit_notes reca_cv_access_log reca_interviews
     reca_invoices reca_payments reca_placements reca_portal_access_grants reca_refunds reca_requisitions reca_saved_searches
     reca_temp_assignments reca_timesheets'),
    ('secureaccess', 'sda_access_log sda_collaborator_log sda_collaborators sda_recipients sda_share_items sda_shares'),
    ('security', 'guard_device_activation_codes security_access_points security_advance_surveys security_alarm_events security_api_keys
     security_armoury security_armoury_logs security_audit_log security_branch_assignments security_branches security_cameras
     security_checkpoint_logs security_checkpoints security_client_requests security_contacts security_cp_evidence
     security_declined_principals security_detail_assignments security_device_policy security_device_sessions security_devices
     security_dispatches security_gate_register_entries security_grade_rates security_guard_competencies
     security_guard_complaint_events security_guard_complaints security_guard_current_location security_guard_documents
     security_guard_location_pings security_guard_push_tokens security_guard_rate_history security_guard_ratings
     security_guard_reviews security_guard_score_history security_guard_screening_records security_guard_tokens
     security_guard_work_category security_guards security_incident_events security_incidents security_invoice_drafts
     security_itinerary_stops security_ob_entries security_ob_signoffs security_patrol_rounds security_patrol_routes
     security_pay_premium_settings security_payroll_line_items security_payroll_periods security_post_order_acknowledgements
     security_post_order_attachments security_post_orders security_posts security_principal_vetting security_principals
     security_protection_details security_protection_vehicles security_public_holiday_overrides security_readiness_settings
     security_regions security_report_recipients security_report_runs security_report_settings security_resource_custody
     security_risk_settings security_rotation_assignments security_rotation_patterns security_shift_swap_requests security_shifts
     security_site_posts security_site_rates security_sites security_sla_targets security_user_regions security_user_scopes
     security_webhook_deliveries security_webhook_subscriptions security_working_time_policies'),
    ('settings', 'setting_versions'),
    ('shared', 'idempotency_keys org_unit_sources person_identities'),
    ('supplychain', 'sc_approval_limit_policy sc_approval_limits sc_budget_commitments sc_budget_events sc_budget_overrides sc_budgets
     sc_category_price_tolerance sc_contract_lines sc_contracts sc_count_policy sc_exchange_rates sc_goods_receipts sc_gr_lines
     sc_inventory sc_match_exceptions sc_match_tolerances sc_po_amendment_lines sc_po_amendments sc_po_lines sc_po_versions
     sc_procurement_policy sc_purchase_orders sc_purchase_requisitions sc_quality_inspection_lines sc_quality_inspections
     sc_quarantine_holds sc_quotation_lines sc_quotations sc_requisition_conversions sc_requisition_lines
     sc_requisition_lines_legacy sc_requisitions sc_rfq_events sc_rfq_invitations sc_rfq_lines sc_rfqs sc_stock_count_lines
     sc_stock_count_lines_v86 sc_stock_counts sc_stock_counts_v86 sc_stock_locations sc_stock_movements sc_stock_transfers
     sc_supplier_bank_changes sc_supplier_documents sc_supplier_events sc_supplier_invoice_attachments sc_supplier_invoice_lines
     sc_supplier_invoice_lines_legacy sc_supplier_invoices sc_supplier_items sc_supplier_portal_grants sc_supplier_return_lines
     sc_supplier_returns sc_supplier_vat sc_suppliers sc_transfer_lines'),
    ('tasks', 'task_activity task_attachments task_board_audit task_board_members task_boards task_checklist_items task_columns task_comments
     task_saved_filters task_settings task_time_logs task_watchers tasks tasks_plan_limits'),
    ('training', 'training_audit_log training_certificates training_courses training_enrollments training_requirements training_session_costs
     training_sessions'),
    ('trainingprovider', 'trainprov_accreditation_events trainprov_accreditation_evidence trainprov_accreditation_scopes trainprov_accreditations
     trainprov_appointment_snapshots trainprov_assessment_attempt_events trainprov_assessment_attempts
     trainprov_assessment_decisions trainprov_assessment_instrument_events trainprov_assessment_instruments
     trainprov_assessment_moderations trainprov_attendance trainprov_attendance_events trainprov_audit_actions
     trainprov_audit_items trainprov_audit_template_versions trainprov_audit_templates trainprov_audits trainprov_authorities
     trainprov_certificates trainprov_clients trainprov_cohort_events trainprov_cohort_facilitators trainprov_cohort_members
     trainprov_cohorts trainprov_completions trainprov_courses trainprov_delegates trainprov_delivery_sites trainprov_enrollments
     trainprov_enrolment_funding trainprov_funders trainprov_invoices trainprov_learner_application_events
     trainprov_learner_applications trainprov_learner_documents trainprov_learner_enrolment_events trainprov_learner_enrolments
     trainprov_learner_events trainprov_learner_merges trainprov_learner_portal_grants trainprov_learners
     trainprov_learnership_agreements trainprov_lesson_progress trainprov_lessons trainprov_lms_links
     trainprov_portal_access_grants trainprov_practitioner_appointment_events trainprov_practitioner_appointments
     trainprov_practitioners trainprov_price_lines trainprov_profiles trainprov_programme_modules trainprov_programme_offerings
     trainprov_programme_resource_needs trainprov_programme_versions trainprov_programme_workplace_hours trainprov_programmes
     trainprov_qualification_versions trainprov_qualifications trainprov_report_obligations trainprov_report_periods
     trainprov_rpl_applications trainprov_rpl_evidence trainprov_sampling_actions trainprov_sampling_draw_items
     trainprov_sampling_draws trainprov_sampling_rule_versions trainprov_sampling_rules trainprov_sessions
     trainprov_site_permissions trainprov_site_resource_events trainprov_site_resources trainprov_slot_resources
     trainprov_timetable_overrides trainprov_timetable_slots trainprov_venues trainprov_workplace_logs
     trainprov_workplace_placements'),
    ('usage', 'usage_events'),
    ('warehousing', 'audit_events whse_activity_accruals whse_activity_rates whse_adjustment_requests whse_allocation_events whse_billing_day_rules
     whse_billing_holidays whse_billing_invoices whse_billing_terms whse_clients whse_count_lines whse_count_sessions
     whse_dispatch_manifests whse_dock_appointments whse_inbound_shipment_lines whse_inbound_shipments whse_inventory whse_items
     whse_kit_build_lines whse_kit_builds whse_kit_recipe_lines whse_kit_recipes whse_kit_unbuild_lines whse_kit_unbuilds
     whse_labour_corrections whse_labour_timers whse_license_plates whse_location_accruals whse_location_temp_limits
     whse_locations whse_lots whse_order_lot_allocations whse_outbound_order_lines whse_outbound_orders whse_outbox_events
     whse_package_items whse_packages whse_pick_wave_orders whse_pick_waves whse_plate_lines whse_portal_access_grants
     whse_profile whse_receipt_events whse_receipt_inspections whse_replen_rules whse_return_lines whse_return_receipts
     whse_returns whse_serial_events whse_serials whse_stock_alerts whse_stock_movements whse_stock_thresholds
     whse_storage_accruals whse_storage_tariffs whse_tariff_requests whse_tasks whse_temperature_readings whse_tenant_subscription
     whse_tier_overrides whse_transfer_lines whse_transfer_orders whse_usage_events whse_warehouses whse_webhook_deliveries
     whse_webhooks'),
    ('workers', 'sync_items worker_activation_codes worker_activity_days worker_apps worker_devices worker_sessions worker_settings workers');

INSERT INTO hf_rls_modules (module) SELECT module FROM l UNION SELECT 'platform';
INSERT INTO hf_rls_tables (table_name, module) SELECT t, module FROM l, regexp_split_to_table(names, '\s+') t WHERE to_regclass(quote_ident(t)) IS NOT NULL;
UPDATE hf_rls_tables SET shared_rows = TRUE WHERE table_name IN ('approval_rules', 'clinic_medication_catalogue', 'clinic_procedure_catalogue', 'clinic_question_group', 'clinic_visit_type_group', 'clinic_visit_type_stage', 'legalcompliance_regulatory_events', 'legalcompliance_regulatory_instruments', 'legalcompliance_regulatory_requirements', 'legalcompliance_regulatory_versions');
-- Tables of keys, links and people, which are read to find out which company is asking.
UPDATE hf_rls_tables SET door = 'TRUE' WHERE table_name IN (SELECT regexp_split_to_table('acc_portal_access_grants ap_confirmation_links auditor_access_grants bk_portal_access_grants booka_portal_access_grants collagency_portal_access_grants compliance_portal_grants contract_negotiation_links
contract_signing_tokens crm_capture_keys debtcollection_webhook_endpoints email_verification_tokens fleet_telematics_ingest_keys fm_portal_access_grants fuel_import_keys fuel_portal_access_grants hr_employee_portal_access_grants
ins_broker_links insbrok_client_links lp_portal_access_grants mfa_challenges password_reset_tokens pay_employee_access pay_portal_access_grants payment_event_endpoints platform_api_keys project_portal_grants
prop_owner_portal_grants prop_portal_access_grants property_auditor_links reca_candidate_portal_grants reca_portal_access_grants refresh_tokens sc_supplier_portal_grants sda_collaborators sda_recipients security_api_keys tenants
security_guard_tokens trainprov_learner_portal_grants trainprov_portal_access_grants user_invitations users whse_portal_access_grants worker_devices worker_sessions', '\s+'));
UPDATE hf_rls_tables t SET door = d.col || ' IS NOT NULL' FROM (VALUES ('booka_bookings', 'manage_token'), ('bookings', 'manage_token'), ('cre_delivery_packages', 'token'), ('cre_job_portals', 'token'), ('cre_proof_approvers', 'approval_token'), ('cre_proofs', 'approval_token'), ('desk_tickets', 'public_token'), ('lease_signers', 'token_hash'), ('maintenance_jobs', 'portal_token_hash'), ('mkt_contact_preferences', 'unsubscribe_token'), ('mkt_forms', 'slug'), ('mkt_optin_requests', 'token_hash'), ('projects', 'client_portal_token'), ('property_listings', 'token'), ('quotes', 'public_access_token'), ('rec_applicants', 'portal_token'), ('reca_interviews', 'response_token'), ('security_sites', 'portal_token')) d(name, col) WHERE t.table_name = d.name;
-- The order to go in. 1: only signed-in people of one company. 2: the same, with money, health or jobs in it. 3: also links in emails and web forms.
-- 4: also customer portals. 5: works before the company is known, or for several companies by design.
UPDATE hf_rls_modules m SET wave = w.n FROM (VALUES (1, 'tasks expenses pos catalogue training approvals controls evidence settings usage documents agriculture facilities'), (2, 'invoicing accounting ap hr clinic security legalcompliance internalaudit compliancetender earthmoving fleet insurance events notifications payments paymentevents'), (3, 'crm bookings desk creative marketing recruiter contracting property projects debtcollection supplychain'), (4, 'payrollbureau warehousing fuel facilitiesmanagement trainingprovider complianceservices recruitmentagency collectionsagency bookkeeping bookingagency legalpractice insurancebrokerage'), (5, 'identity organisation accountant auditor auditpractice secureaccess admin billing workers apikeys shared platform')) w(n, names) WHERE m.module = ANY (string_to_array(w.names, ' '));
-- Security was already strict in this database: it stays strict.
UPDATE hf_rls_modules SET mode = 'STRICT' WHERE module = 'security' AND (SELECT strict FROM hf_rls_config WHERE only_row);
DO $$ DECLARE t text; BEGIN FOR t IN SELECT table_name FROM hf_rls_tables ORDER BY 1 LOOP PERFORM hf_rls_put(t); END LOOP; END $$;
SELECT hf_rls_apply_all();

-- A view reads with the rights of whoever owns it, which would walk around the rules above. These read with the rights of whoever asks.
DO $$ DECLARE v text; BEGIN
    FOR v IN SELECT c.relname FROM pg_class c WHERE c.relnamespace = current_schema()::regnamespace AND c.relkind = 'v' AND c.relname NOT LIKE 'hf\_%'
              AND NOT EXISTS (SELECT 1 FROM pg_depend d WHERE d.objid = c.oid AND d.deptype = 'e') LOOP
        EXECUTE format('ALTER VIEW %I SET (security_invoker = true)', v);
    END LOOP; END $$;
