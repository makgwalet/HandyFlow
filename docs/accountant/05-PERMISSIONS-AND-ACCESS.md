# Accountant: permissions and access

Who can do what, who can see which client, which actions need a second person, and how the old coarse permissions are being retired.

Two separate questions are answered for every request, and both must pass:

1. **Permission**: does the caller's role hold the authority for this action (`@PreAuthorize` on the endpoint)?
2. **Client access**: may the caller work with *this client* (assignment, or `ACCOUNTANT_ALL_CLIENTS`)?

## 1. Client access

| Caller holds | Sees |
|---|---|
| `ACCOUNTANT_ALL_CLIENTS` | Every client of the practice |
| Anything else | Only the clients assigned to them (`acc_client_assignments`) |

How it is enforced, in two places so neither can be forgotten:

- **A request interceptor** (`ClientAccessConfig`) checks every URL of the form `/api/v1/accountant/clients/{id}/...`. A caller who is neither assigned nor holding `ACCOUNTANT_ALL_CLIENTS` gets **403 `CLIENT_NOT_ASSIGNED`** before the controller runs.
- **The services** (`ClientAccessService.require` and `.visible`) check endpoints that name a client some other way (a fee note id, a time entry id) and filter every list down to the clients the caller may see.

Consequences worth knowing:

- Counts and member lists on groups and branches include **only the clients the caller can see**, so the same branch can show different totals to two users. Deleting a branch counts every client, including hidden ones.
- A holder in an ownership link whom the caller cannot see appears as "A client you do not have access to".
- Practice-wide **trends** (the daily Needs-attention counts) are shown only to people who see all clients, so a restricted user cannot work out figures for clients they cannot see. The usage report needs `ACCOUNTANT_PRACTICE_MANAGE` and holds counts only.
- **A branch does not restrict visibility.** It only organises clients. Branch-restricted visibility is an open decision (see [12-DECISIONS-AND-OPEN-ITEMS.md](12-DECISIONS-AND-OPEN-ITEMS.md)).
- The client portal is a different URL tree with its own authority (`PORTAL_USER`) and its own grant check; it is not affected by the above.

## 2. Permission catalogue

Generated from the migrations and the controllers. "Endpoints" is the number of endpoints that name the permission. `ACCOUNTANT_READ` and `ACCOUNTANT_WRITE` are the **legacy** permissions (section 5).

<!--GEN:PERMISSIONS-->
| Permission | Area | Sensitivity | What it allows | Endpoints |
|---|---|---|---|---|
| `ACCOUNTANT_ALL_CLIENTS` | all | NORMAL | See every client of the practice, not only the ones you are assigned to | 0 |
| `ACCOUNTANT_ASSIGN` | assign | NORMAL | Assign staff to practice clients | 2 |
| `ACCOUNTANT_BILLING_CONFIG` | billing_config | SENSITIVE | Confirm the practice's VAT registration and switch tax invoices on or off | 1 |
| `ACCOUNTANT_BILLING_WRITE` | billing | FINANCIAL | Create and send fee notes, and bill service runs | 3 |
| `ACCOUNTANT_CLIENT_READ` | client | NORMAL | Read practice clients, deadlines, time, letters, service schedules, document requests and assignments | 25 |
| `ACCOUNTANT_CLIENT_WRITE` | client | NORMAL | Create, change and archive practice clients, and raise document requests | 16 |
| `ACCOUNTANT_ENGAGEMENT_WRITE` | engagement | NORMAL | Engagement letters, service schedules, and preparing, reviewing and sending back a financial year | 13 |
| `ACCOUNTANT_FICA_APPROVE` | fica | SENSITIVE | Verify FICA documents and mark a client's FICA complete | 2 |
| `ACCOUNTANT_FICA_PROFILE_READ` | fica_profile | SENSITIVE | See a client's FICA risk profile, including PEP checks on linked people | 4 |
| `ACCOUNTANT_FICA_PROFILE_WRITE` | fica_profile | SENSITIVE | Record and review a client's FICA risk profile and PEP checks | 4 |
| `ACCOUNTANT_FICA_READ` | fica | SENSITIVE | Read and download FICA/KYC identity documents | 2 |
| `ACCOUNTANT_FICA_WRITE` | fica | NORMAL | Upload and delete FICA documents | 2 |
| `ACCOUNTANT_FINANCE_READ` | finance | FINANCIAL | Read client journals, trial balances, charts of accounts, fee notes, payments and debtors | 18 |
| `ACCOUNTANT_JOURNAL_POST` | journal | FINANCIAL | Approve and post a journal prepared by someone else | 1 |
| `ACCOUNTANT_JOURNAL_WRITE` | journal | FINANCIAL | Create journals, submit them for review, and manage the client chart of accounts | 4 |
| `ACCOUNTANT_PAYMENT_RECORD` | payment | FINANCIAL | Record a payment received against a fee note | 1 |
| `ACCOUNTANT_PERIOD_CLOSE` | period | FINANCIAL | Close a client's accounting month so no more journals can be dated in it | 1 |
| `ACCOUNTANT_PERIOD_REOPEN` | period | SENSITIVE | Reopen a closed client month, with a recorded reason | 1 |
| `ACCOUNTANT_PORTAL_MANAGE` | portal | SENSITIVE | Invite client portal users and revoke their access | 2 |
| `ACCOUNTANT_PRACTICE_MANAGE` | practice | SENSITIVE | Change the practice profile | 6 |
| `ACCOUNTANT_PRACTICE_READ` | practice | FINANCIAL | Read workload, work in progress, profitability, the attention list, staff time summary and the practice profile | 8 |
| `ACCOUNTANT_READ` | read | NORMAL | View accountant practice client document requests | 58 |
| `ACCOUNTANT_RISK_RULES_APPROVE` | risk_rules | SENSITIVE | Approve or reject a submitted version of the client risk rules | 2 |
| `ACCOUNTANT_RISK_RULES_MANAGE` | risk_rules | SENSITIVE | Propose and submit a new version of the client risk rules, and name the compliance officer | 3 |
| `ACCOUNTANT_SIGNOFF` | signoff | SENSITIVE | Sign off a client's financial year, and reopen a signed-off year | 2 |
| `ACCOUNTANT_TAX_INVOICE_ISSUE` | tax_invoice | FINANCIAL | Issue a VAT tax invoice from a fee note, and issue credit notes against tax invoices | 2 |
| `ACCOUNTANT_TAX_RULES_APPROVE` | tax_rules | SENSITIVE | Approve or reject a submitted tax rule version, recording the reviewing practitioner | 2 |
| `ACCOUNTANT_TAX_RULES_MANAGE` | tax_rules | SENSITIVE | Propose and submit a new version of the practice's tax rules | 2 |
| `ACCOUNTANT_TAX_WRITE` | tax | NORMAL | Generate tax deadlines and record filings | 3 |
| `ACCOUNTANT_TIME_WRITE` | time | NORMAL | Log, change and delete time entries | 3 |
| `ACCOUNTANT_WORKPAPER_READ` | workpaper | SENSITIVE | Read and download workpaper folders, files and their audit log | 5 |
| `ACCOUNTANT_WORKPAPER_REVIEW` | workpaper | SENSITIVE | Mark a workpaper file reviewed | 0 |
| `ACCOUNTANT_WORKPAPER_WRITE` | workpaper | NORMAL | Workpaper folders and files: upload, delete, restore and mark prepared | 5 |
| `ACCOUNTANT_WRITE` | write | NORMAL | Update accountant practice client document requests | 59 |
<!--/GEN:PERMISSIONS-->

Reading the catalogue:

- **`ACCOUNTANT_WORKPAPER_REVIEW` shows 0 endpoints** because it is checked inside the workpaper status endpoint (so the rule "the preparer cannot review" and the one-person-practice carve-out can share one decision), not in an annotation. `ACCOUNTANT_ALL_CLIENTS` also shows 0 because it is read by the client access check, not by an endpoint.
- **`ACCOUNTANT_PRACTICE_MANAGE` is described as "change the practice profile"** but also gates the Branches administration, the Usage report and the accountable-institution setting. It means "change how the practice itself is set up".
- **The descriptions of `ACCOUNTANT_READ` and `ACCOUNTANT_WRITE` are the original seed text** ("View/Update accountant practice client document requests"). They are far narrower than what the permissions actually opened. Do not use them to decide who to keep them on; use the endpoint counts and section 5.

Sensitivity values come from the IAM permission metadata: `NORMAL`, `FINANCIAL` (moves or reveals money), `SENSITIVE` (identity data, approvals, configuration). `grantable_by` is `ADMIN` for every accountant permission. No accountant permission requires a second person at grant time (`requires_second_person = false`); the second-person controls below are enforced inside the actions.

## 3. Who received what when the permissions were created

Nobody's access changed when a permission was introduced. Each migration gave the new permission to the roles that already did the equivalent job.

| Migration | New permissions | Granted automatically to roles holding |
|---|---|---|
| V1082 | 14 write permissions | `ACCOUNTANT_WRITE` (all 14) |
| V1083 | 5 read permissions | `ACCOUNTANT_READ` (all 5) |
| V1084 | `PERIOD_CLOSE`, `PERIOD_REOPEN` | `ACCOUNTANT_SIGNOFF` (nobody could close a month before) |
| V1088 | `TAX_RULES_MANAGE`, `TAX_RULES_APPROVE` | `ACCOUNTANT_SIGNOFF` |
| V1089 | `BILLING_CONFIG`, `TAX_INVOICE_ISSUE` | `ACCOUNTANT_SIGNOFF` |
| V1093 | `FICA_PROFILE_READ`, `FICA_PROFILE_WRITE` | `ACCOUNTANT_FICA_APPROVE` |
| V1094 | `RISK_RULES_MANAGE`, `RISK_RULES_APPROVE` | `ACCOUNTANT_SIGNOFF` |

**Administrators do not receive the partner-level permissions** (period close and reopen, tax rules, tax invoices, risk rules) or the FICA profile permissions. The IAM manifests `docs/iam/E6_OWNER_MANIFEST.csv` and `docs/iam/E6_ADMINISTRATOR_MANIFEST.csv` (424 lines each) record this, with addenda in `docs/iam/E6_MANIFESTS.md`.

## 4. Segregation of duties (who must not approve their own work)

These are enforced in code, not just by role design. The tests that cover them are listed in [10-TESTING.md](10-TESTING.md).

| Action | Rule | Refusal |
|---|---|---|
| Review a workpaper file | The preparer cannot review it. Needs `ACCOUNTANT_WORKPAPER_REVIEW` | 403 `SEGREGATION_OF_DUTIES` or `REVIEW_PERMISSION_REQUIRED` |
| Sign off a workpaper file, or reopen a signed-off one | The preparer cannot sign off. Needs `ACCOUNTANT_SIGNOFF` | 403 `SEGREGATION_OF_DUTIES` or `SIGNOFF_PERMISSION_REQUIRED` |
| One-person practice | If nobody else holds the needed permission, the same person may review or sign off **with a written reason** (10 to 300 characters). The audit log records "same person, no one else available" and the server logs a warning | none, but recorded |
| A signed-off file | Cannot be deleted or superseded by a same-named upload until reopened | 409 `FILE_LOCKED` |
| Post a journal | The person who prepared a journal cannot approve and post it. Needs `ACCOUNTANT_JOURNAL_POST` | 400 `SAME_PERSON` |
| Journal in a closed month or a signed-off year | Refused, nothing saved | 400 `PERIOD_LOCKED` (month) or `ENGAGEMENT_SIGNED_OFF` (year), nothing saved |
| Financial year (engagement) | Reviewer cannot be the preparer; sign-off cannot be by the preparer unless nobody else holds the permission (then logged); a signed-off year can only be reopened by a partner, with a reason of 10 to 500 characters | 400 `ENGAGEMENT_REFUSED` (403 `ENGAGEMENT_REFUSED` when a non-partner tries to reopen a signed-off year) |
| Approve a tax rule version | The proposer cannot approve. Approval needs the reviewing practitioner's name, registration number, approval date (not in the future) and the SARS or legislative reference | 400 `BAD_APPROVAL` |
| Approve a risk rule version | The proposer cannot approve. Approval is blocked until a **compliance officer is named**; if the officer is linked to a user, only that user can approve | 400 `BAD_APPROVAL` (naming the officer problem: 400 `BAD_OFFICER`) |
| Submit, reject | Only a draft can be submitted and only a submitted set rejected; a rejection needs a reason | 409 `BAD_STATE`, 400 `REASON_REQUIRED` |
| Lifecycle move on a client that is not ready | Only someone holding `ACCOUNTANT_SIGNOFF` may override, with a reason of at least 10 characters. The override and what was outstanding are recorded | 400 `LIFECYCLE_MOVE` |
| Close or reopen a client month | Close needs `ACCOUNTANT_PERIOD_CLOSE`; reopen needs `ACCOUNTANT_PERIOD_REOPEN`, a reason of 10 to 500 characters, and is refused while the financial year is signed off | 400 `CLOSE_REFUSED`, `REOPEN_REFUSED` |
| Switch tax invoices on, issue one, issue a credit note | Needs the partner-level permissions and an open gate (section 3 of the business rules) | 409 `GATE_CLOSED`, 400 `INVALID_TAX_INVOICE`, `INVALID_CREDIT_NOTE`, 409 `ALREADY_ISSUED` |
| Raise a fee note versus record the payment | Two permissions (`BILLING_WRITE`, `PAYMENT_RECORD`). The billing clerk template holds both because small practices cannot split them; a practice that can should give them to two people | 403 from the permission check |
| Archive a client | Refused while fee notes are outstanding | 409 `CLIENT_HAS_OUTSTANDING_INVOICES` |

## 5. Retiring the legacy permissions

`ACCOUNTANT_WRITE` (59 endpoints) and `ACCOUNTANT_READ` (52) were the original two permissions. Endpoints still accept them **or** the replacement, so no one lost access during the split. A role that still holds either can do everything that permission used to cover, which defeats a narrow role template.

The retirement is deliberately **not a Flyway migration**, because the right moment depends on how each practice's roles are set up. It is two scripts in `docs/accountant/`:

| Script | Purpose | Safe to run? |
|---|---|---|
| `check-permission-split.sql` | Finds any role holding a legacy permission but not all of its replacements | Read only |
| `check-role-templates.sql` | Shows which roles still hold the legacy permissions | Read only |
| `check-legacy-readiness.sql` | Roles still on the old permissions with how many replacements each holds; roles that hold READ without `ACCOUNTANT_ALL_CLIENTS`; who holds the four sensitive permissions | Read only |
| `retire-legacy-permissions.sql` | Removes `ACCOUNTANT_WRITE` from a role only if it holds all 14 replacements, and `ACCOUNTANT_READ` only if it holds all 5. Other roles are skipped and listed with what they lack | **Dry run unless run with `-v apply=on`**. It prints what it removed, which is the undo list |

Run order: apply the patches, run `mvn test`, then the three checks, then the retire script as a dry run, then with `-v apply=on`. The script deletes `role_permissions` rows only; it never deletes the permission rows, `ACCOUNTANT_ALL_CLIENTS`, `ACCOUNTANT_SIGNOFF` or `ACCOUNTANT_ASSIGN`.

Two tests guard the code side: `AccountantLegacyRetirementTest` fails if any accountant endpoint accepts a legacy permission without a replacement, and `legacyPermissionUse.test.ts` does the same for screens. Once no role has held the legacy permissions for a release, the permission rows and the names in code can be removed in a later clean-up.

## 6. Role templates

`ROLE-TEMPLATES.md` lists seven starting roles (Partner, Manager, Senior accountant, Junior or preparer, Billing clerk, FICA or compliance officer, Read-only reviewer) with every permission as a yes or blank and the reason for each choice. **Nothing is created for you**: roles belong to each tenant. Build the role from the template and leave the two legacy permissions off.

Permissions added after the templates were written, and where they fit:

| Permission | Suggested holders |
|---|---|
| `ACCOUNTANT_PERIOD_CLOSE`, `ACCOUNTANT_PERIOD_REOPEN` | Partner (already in the template) |
| `ACCOUNTANT_TAX_RULES_MANAGE`, `_APPROVE`, `ACCOUNTANT_BILLING_CONFIG`, `ACCOUNTANT_TAX_INVOICE_ISSUE` | Partner only. The practitioner who approves tax rules is a named person, not necessarily a user |
| `ACCOUNTANT_FICA_PROFILE_READ`, `_WRITE` | FICA or compliance officer; Partner. Not Junior, Billing clerk or Administrator |
| `ACCOUNTANT_RISK_RULES_MANAGE`, `_APPROVE` | Partner. Approval should sit with the named compliance officer's user |
| `ACCOUNTANT_PRACTICE_MANAGE` (also gates Branches admin, the Usage report and the accountable-institution setting) | Partner |

## 7. Decision of 2026-12-03: sensitive permissions and Administrator

For new and future role templates, an Administrator keeps ordinary administrative control but does **not** automatically get `ACCOUNTANT_JOURNAL_POST`, `ACCOUNTANT_FICA_APPROVE` or `ACCOUNTANT_WORKPAPER_REVIEW`. `ACCOUNTANT_PAYMENT_RECORD` is given only where the practice needs it, and recording a payment is separate from approving one. These go to the person who does the job. Existing users keep what they hold until the practice reviews them; no migration removes access. `check-legacy-readiness.sql` lists who holds these four today so the decision can be applied on purpose.

## 8. What the screens do with permissions

- The navigation hides sections the caller cannot use. Buttons without the permission are hidden or disabled.
- Hiding is a convenience only; the server enforces every rule above.
- The dashboard and client detail are base reads (`ACCOUNTANT_CLIENT_READ`). Their finance figures (unbilled WIP, outstanding, invoice list, fee notes, journals) appear only with `ACCOUNTANT_FINANCE_READ`; otherwise the response carries `financeHidden: true` and the screen says "Not shown", never a misleading R 0.00.
- PEP and high-risk country factors count in a risk suggestion **only for callers holding `ACCOUNTANT_FICA_PROFILE_READ`**. Everyone else, and the practice attention list, get the suggestion without them, so PEP data cannot leak through the factor text.
- Nothing from the FICA risk profile, PEP checks or risk assessments is shown on the client portal.
