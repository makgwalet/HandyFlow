# Settings registry

Built on 27 December 2026 (V1533). One screen, one search, one history and one set of rules for settings. The values stay with the modules.

## How it fits together

- A module declares its settings in a bean, `shared.SettingsContributor`: groups of `SettingDefinition`, and lists or tools ("panels") that have a screen of their own.
- `settings.SettingsRegistry` finds these at start-up. Two settings with one key, a standard value that is not allowed, or a setting that nobody may change stop the server from starting.
- The contributor is an **adapter**. `read` and `write` go through the module's own services to the table the module always had. Old endpoints and everything that reads those tables go on working.
- `setting_versions` holds the history, and the values of single branches. Nothing is cached.

| Moved | Contributor | Table |
|---|---|---|
| Company, sign-in protection | `identity…CompanySettings` | `tenants`, `login_lockout_settings` |
| Invoicing | `invoicing…InvoicingSettings` | `inv_approval_settings`, `inv_document_defaults`, `inv_reminder_settings`, `inv_sms_settings`, `invoice_write_off_settings` |
| Fuel | `fuel…FuelSettingsList` | `fuel_settings` |
| HR | `hr…HrSettings` | `hr_payroll_settings`, `hr_payslip_delivery_settings`, `hr_retention_settings` |

Panels: logo, legal entities, API keys, payment notifications, VAT, numbering, branches, custom fields, latest texts, Xero or Sage export, opening debtors. They have no history here. VAT has its own.

## Which value counts

Site, the units above it, the legal entity of the nearest of them, company, HandyFlow's standard. The nearest one wins, and empty is a value of its own. A reset takes the value of a place away, and what is
above it counts again.

A setting may be `perBranch()` only when the module asks `SettingOverrides` for the record it is working on. Otherwise a branch could be given a value that does nothing. Today:

| Setting | Asked by | For |
|---|---|---|
| Approval limit of invoices | `InvoiceApprovalService` | the branch of the invoice |
| Default notes | `DocumentDefaultsService` | the branch chosen in the editor |
| Dip tolerance and SMS limit | `FuelService` | the depot of the tank |

## Who sees and changes what

1. The company has the module, by the same answer the module itself gets (`FeatureGuard.verdict`). Without it the setting does not exist: not listed, and 404.
2. The person holds a right to read or to change it. These are the rights the old screens asked for; no permission is new.
3. The role with that right covers the place. A role for Durban changes Durban and what is under it, and for the company only looks. Other places are 404.

A cancelled module keeps its values and lines. They are hidden, and come back with the module.

History needs the right to change the setting, or `AUDIT_READ`. That permission belongs to Internal Audit today, so it is not the only way in.

## Endpoints

| | |
|---|---|
| `GET /settings/definitions` | sections, cards and settings for this person, and the places they can choose |
| `GET /settings/values?scope=` | `COMPANY`, `ENTITY:{id}` or `UNIT:{id}`; value, where it comes from, `version` |
| `PUT /settings/values?scope=` | `{changes: [{key, value or reset or restore, version}], reason, startsOn}`, all or none |
| `GET /settings/history/{key}?scope=` | the last 100 lines |
| `DELETE /settings/booked/{id}` | cancels a change that has not started |

`409 VERSION_CONFLICT` has the values as they are now. `422 VALIDATION_FAILED` has every problem with its field. The version covers the value itself, so a change in an old screen of a module is noticed too.

## History

- A line is never changed (a trigger refuses it). Restoring adds a new one.
- The first change also writes down what was there before (`FOUND`). A change that went past Settings shows as "changed outside Settings", without a name.
- Sensitive values are encrypted in the table and only their last four characters leave the server.
- A change can start on a later day, at midnight in the company's time zone. A branch's value then counts by itself. A company's value is written into the module by the job
  `settings-booked-changes`, every five minutes. When the module refuses it, the line says so (`FAILED`) and nothing changes.

## Adding a module

1. A `SettingsContributor` bean in `application/internal`. Keys never change and never get another meaning.
2. Go through the services that exist, and send along what they save in the same call. `FuelSettingsListTest` shows the test: change each setting alone, and all others must stay.
3. `perBranch()` only together with the call to `SettingOverrides`.
4. When the way a value is written changes, raise `shaped(n)` and read the older ones in `convert`.
5. On the web put `<ModuleSettings module="…" />` in the module's settings page.

The order for the other modules is in `MODULES_PLAN.md`.

## Not built

- **A second person for a change.** The definition has the field, and the server does not start with a setting that uses it, so it cannot be forgotten.
- Time zone and financial year of the company. Nothing in the application can change them yet, so there was nothing to move.
- Settings in Ctrl K, company defaults for notifications, and a tab for privacy.
