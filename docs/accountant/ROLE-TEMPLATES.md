# Accountant standard role templates

These are the starting points for roles in a practice. They use the permissions added by V1082 (writes) and V1083 (reads). **Nothing here is created for you**: roles belong to each tenant, so a template is a list you give to an Owner or Administrator to build with. Build the role, give it the permissions in its row, and leave `ACCOUNTANT_WRITE` and `ACCOUNTANT_READ` off it. A role that still holds either old permission can do everything that permission covered, which defeats the template.

Run `check-permission-split.sql` and `check-role-templates.sql` first. Only take the two old permissions off existing roles after the first returns no rows.

| Permission | Partner | Manager | Senior accountant | Junior / preparer | Billing clerk | FICA / compliance officer | Read-only reviewer |
|---|---|---|---|---|---|---|---|
| ACCOUNTANT_CLIENT_READ | yes | yes | yes | yes | yes | yes | yes |
| ACCOUNTANT_FICA_READ | yes | yes | yes | | | yes | yes |
| ACCOUNTANT_FINANCE_READ | yes | yes | yes | | yes | | yes |
| ACCOUNTANT_PRACTICE_READ | yes | yes | | | | | yes |
| ACCOUNTANT_WORKPAPER_READ | yes | yes | yes | yes | | | yes |
| ACCOUNTANT_CLIENT_WRITE | yes | yes | yes | | | yes | |
| ACCOUNTANT_PORTAL_MANAGE | yes | yes | | | | | |
| ACCOUNTANT_PRACTICE_MANAGE | yes | | | | | | |
| ACCOUNTANT_FICA_WRITE | yes | yes | yes | | | yes | |
| ACCOUNTANT_FICA_APPROVE | yes | yes | | | | yes | |
| ACCOUNTANT_TAX_WRITE | yes | yes | yes | | | yes | |
| ACCOUNTANT_JOURNAL_WRITE | yes | yes | yes | yes | | | |
| ACCOUNTANT_JOURNAL_POST | yes | yes | yes | | | | |
| ACCOUNTANT_BILLING_WRITE | yes | yes | yes | | yes | | |
| ACCOUNTANT_PAYMENT_RECORD | yes | yes | | | yes | | |
| ACCOUNTANT_TIME_WRITE | yes | yes | yes | yes | yes | | |
| ACCOUNTANT_ENGAGEMENT_WRITE | yes | yes | yes | | | | |
| ACCOUNTANT_WORKPAPER_WRITE | yes | yes | yes | yes | | | |
| ACCOUNTANT_WORKPAPER_REVIEW | yes | yes | yes | | | | |
| ACCOUNTANT_ASSIGN | yes | yes | | | | | |
| ACCOUNTANT_ALL_CLIENTS | yes | yes | | | | | yes |
| ACCOUNTANT_SIGNOFF | yes | | | | | | |
| ACCOUNTANT_PERIOD_CLOSE | yes | | | | | | |
| ACCOUNTANT_PERIOD_REOPEN | yes | | | | | | |

## Why the rows look the way they do

- **Preparing and approving are different roles.** A junior can write a journal and a workpaper but cannot post the journal (`JOURNAL_POST`) or mark the workpaper reviewed (`WORKPAPER_REVIEW`). The code also refuses to let the person who prepared something approve it.
- **Billing and receiving money are different roles.** `BILLING_WRITE` raises the fee note; `PAYMENT_RECORD` records that the money arrived. The billing clerk template holds both because small practices cannot split them. A practice that can should give them to two people.
- **Only partners close and reopen client months**, because closing is the point after which the numbers are relied on. A practice that wants managers to close months can add `ACCOUNTANT_PERIOD_CLOSE` to the Manager template and keep reopening with the partner.
- **Only partners sign off.** `ACCOUNTANT_SIGNOFF` is held by the Partner template alone, matching the sole-signer rule in the engagement code.
- **Without `ACCOUNTANT_ALL_CLIENTS`, a person sees only the clients assigned to them**, whatever else their role holds. The read-only reviewer holds it because a reviewer who cannot see every client reviews nothing.
- **Identity documents (`FICA_READ`) and workpapers (`WORKPAPER_READ`) are held back from the junior and billing templates** on purpose.
- The dashboard and client detail page are base reads (`CLIENT_READ`). Their finance figures (WIP, debtors, fee notes, journals) appear only for people who also hold `FINANCE_READ`; everyone else sees "Not shown".

These are proposals. Change a row if the practice works differently; the point is that every role is written down and has a reason.

## Decision of 2026-12-03: sensitive permissions are not inherited by Administrator

For **new and future** role templates, an Administrator keeps ordinary administrative control but does **not** automatically get `ACCOUNTANT_JOURNAL_POST`, `ACCOUNTANT_FICA_APPROVE` or `ACCOUNTANT_WORKPAPER_REVIEW`. `ACCOUNTANT_PAYMENT_RECORD` may be given only where the practice needs it, and recording a payment is separate from approving one. Grant these to the person who does the job (Finance Manager or authorised Senior Accountant for journals, the designated FICA/Compliance Officer for FICA, a reviewer for workpapers). Existing users keep what they hold today until the practice reviews them; no migration removes access.
