# Moving the other modules into Settings

Plan of 27 December 2026. Nothing here is built. Until a module moves, its own settings pages work as before and Settings does not list it.

A module moves alone: contributor, test, `<ModuleSettings />` in its page, then remove the old form. Nothing in the database changes, so undoing is taking the contributor out.

| Order | Module | Tables | What to look out for |
|---|---|---|---|
| 1 | POS | `pos_settings`, `pos_card_settings`, `pos_loyalty_settings`, `pos_offline_settings` | Own history in `pos_settings_audit`, keep writing it. Tills belong to stores: decide whether a store is a unit first |
| 1 | Clinic | `clinic_ai_settings`, letterheads | Consent for AI needs a reason. Hours, rooms and appointment types are lists, so panels |
| 1 | Field workers | `worker_settings` | One value. The easiest one |
| 2 | Accounting, Accountant, Bookkeeping | `acc_settings`, `acc_billing_settings`, `acc_fica_settings`, `acc_risk_settings`, `bk_settings` | Ledger accounts need a type that picks an account |
| 2 | Bookings | `booking_email_settings`, `booking_money_settings`, `booking_online_settings`, `booking_privacy_settings` | Online settings are public: check the text before saving |
| 2 | Security | `security_device_policy`, `security_pay_premium_settings`, `security_readiness_settings`, `security_report_settings`, `security_risk_settings`, `security_working_time_policies` | Branches exist, so readiness and reports can be per branch |
| 2 | Fleet | `fleet_driver_score_settings`, `fleet_telematics_settings`, `fleet_vehicle_fuel_settings` | Telematics holds a secret: `hidden()` |
| 3 | Supply Chain | `sc_approval_limit_policy`, `sc_count_policy`, `sc_procurement_policy` | Limits by role are a list, so a panel |
| 3 | Property, Projects, Contracting, Tasks, Desk | `property_settings`, `property_governance_settings`, `project_settings`, `contract_authority_settings`, `contract_escalation_settings`, `task_settings`, `desk_settings` | Governance settings are candidates for a second person |
| 3 | Insurance, Insurance Brokerage, Compliance Services, Legal Compliance, Legal Practice | `ins_settings`, `insbrok_settings`, `insbrok_governance_settings`, `compliance_*_settings`, `legalcompliance_risk_settings` | Trust and KYC settings of Legal Practice have their own history and rules |
| 3 | Debt Collection, Collections Agency | `debtcollection_*_settings`, `collagency_*_settings` | Prescription periods are law: a warning, not only a number |
| 4 | Agriculture, Catalogue, Earthmoving, Marketing, Recruiter, Audit Practice | one table each | Small |
| 4 | Internal Audit | `audit_*_settings` | Its reviewers check others. Ask the owner who may change these |

Not settings of a company, so they stay where they are: `*_entitlement_settings` (access), `notification_preferences`, `user_ui_preferences`, `mkt_contact_preferences` (a person's own), `hf_rls_config`.

## Left over in the modules that moved

| Where | What | Why |
|---|---|---|
| Fuel | the small forms on Automation, Eligibility, Operations policy and Access limits | same table and same services; a change there shows in the history as made outside Settings |
| Fuel | arrival check and proof of delivery on or off | they go through Monitor, Pilot and Enforced |
| Fuel | shift variance rules, parking, alert topics, automatic acceptance | lists, or their own table |
| HR | the forms on Payroll checks | HR is not enforced yet: a company that uses HR without having it would lose them. Remove them when HR is enforced |
| HR | leave rules, tax numbers, UIF details, ledger accounts, employee relations policy | lists, or fields that belong to a filing |
| Invoicing | numbering | a series with a next number that only goes up; no history yet |
