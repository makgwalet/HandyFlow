# Who may do what

Built on 26 December 2026 (V1529 to V1531). The design is in `IAM_TARGET_ARCHITECTURE.md`; this page says how it works now. Accounts and switching company: `SIGN_UP_AND_SIGN_IN.md`.

## Role assignments (V1529)

`role_assignments` replaces `user_roles`: a role with its giver, the reason, a start, an end, and an approval limit. A line is closed, never deleted. `user_roles` is now
a **view** of the assignments that count at this moment, so the queries of the modules did not change and dates work in all of them. New code writes through
`identity.access.RoleAssignments`, which checks the rules:

- Nobody changes their own roles, gives more than they have, or changes somebody who has more.
- Only an Owner gives or takes the Owner role, or touches the access of an Owner.
- A reason is needed. The Owner role has no end date.

The approval limit is checked by `shared.ApprovalLimits`. First user: approving an invoice (`403 ABOVE_APPROVAL_LIMIT`). Other modules still have their own limits or none.

## Owner and Administrator (V1530)

ADMIN became two roles, found by `roles.system_key`, never by name:

| Role | Who | Rights |
|---|---|---|
| OWNER | the active ADMIN who joined first; whoever signs a company up | everything |
| ADMINISTRATOR | every other ADMIN | running the company and its people (`permissions.administrator_holds`), without approving, paying, signing or clinical records |
| BEFORE THE SPLIT | every other ADMIN, beside ADMINISTRATOR | the rest of what ADMIN had, so that nobody lost anything on the day. The Owner takes it away when it suits |

- The Owner keeps approvals, as decided on 4 and 6 November: a business of one person must be able to work. Tab 3 of the audit says "neither includes approval rights by
  default"; that is true for ADMINISTRATOR only.
- There is always at least one Owner. The services say so in words (`409 LAST_OWNER`), and a trigger refuses it whatever path tries, also when two Owners remove each other
  at the same moment.
- **A migration that adds a permission** gives it to `system_key = 'OWNER'`. It sets `administrator_holds` only when somebody decided that administrators get it, and then
  also gives it to the ADMINISTRATOR roles. `name = 'ADMIN'` matches nothing any more.

**Before the upgrade** run `E6_CONVERSION_PREVIEW.sql`. A company with active people and no active ADMIN stops the migration, with its name in the message.
**After it**, `SELECT * FROM access_conversion_checks` has two lines for every person, with what was lost and gained: always empty, or the migration would have stopped.

## Branches, sites and scopes (V1531)

`org_units` is one tree of branches, departments, teams and sites. It is filled from `security_branches`, `inv_branch` and `acc_branches`, and from `fuel_depots` as sites, because
Fuel knows places only as depots. `org_unit_sources` maps each record to its unit; branches of different modules with the same name became one unit. The modules keep their own
tables, and triggers carry a new, renamed or closed record over. A unit that stands for several modules is renamed in the tree only. Settings, Team, Branches and sites shows the tree.

An assignment covers the whole company (`role_assignments.scope = 'ALL'`) or only some units (`UNITS`, with lines in `assignment_scopes`) and everything under them. After the
migration everybody has `ALL`. `UNITS` without a line is nothing, never everything. `OWN` is allowed in the table and not offered yet: no module can say whose record is whose.

`shared.ScopeFilter` is the only reader. `records(tenant, person, module, source)` gives the records of a module that a person's roles cover: null is no limit, empty is none.

- Roles add up within an application. Only roles that give something in it count, so a limit in Fuel does not limit Invoicing.
- A module's own limits (`inv_branch_user`, `fuel_user_scopes`, the site access of Security) go on working. A person passes both.
- What is outside is 404. Fuel's own depot limits keep their 403 with the words that say where to change them.
- Somebody limited to places gives roles only there. The Owner role covers the whole company.

| Module | Units used | Where |
|---|---|---|
| Invoicing | Invoicing branches | `BranchService`, and for every address about one invoice or quote `BranchAccessWebConfig` |
| Security | Security branches; a site without a branch is outside | `SiteScopeService` |
| Fuel | depots | `FuelScopeService` |
| Settings | all units | `SettingsService`: a role for a branch changes that branch only (`docs/settings/SETTINGS_REGISTRY.md`) |

**In every other application a limited role still covers the whole company.** The screen says so where a role is limited. To join: ask `ScopeFilter` for the module's records, filter
lists and totals, answer 404 for the rest, and add a line to this table. Lists and reports in Fuel that are not about one tank or depot are not filtered, as before.

## How fast a change works

`users.access_version` is raised by triggers when an assignment, the rights of a role, the status or the end of a membership changes. A token carries the version
(`acv`) and the moment its rights were read (`rat`). `MembershipVersions` compares them at each request and remembers the answer for 15 seconds, so a removal works within
15 seconds on every server. A start or end date that passes counts too. The answer is then `401 ACCESS_CHANGED` or a plain 403, and the browser renews its token by itself.
`handyflow.access-version.enforce=false` only reports (`ACCESS-VERSION-REPORT`).

## The end of a membership

`POST /people/{id}/end`, or ending the employment of an employee in HR whose sign-in is linked. All roles are closed, all sessions end, and coming back gives no old role by
itself. Other companies of the person are not touched. A last day in the future ends access when that day is over, South African time; the date counts by itself and the job
`identity-membership-ends` only tidies up. The only Owner is not ended: HR shows what to do.

Deactivate is still there for somebody who is only away: their roles wait.

## Asking why

`GET /api/v1/people/{id}/access/explain` lists what somebody can do, by application, with the role that gives it. With `?permission=AP_PAY` it answers six questions: can they
sign in, do they work here, is it on the plan, which role gives it, for which records, and is there another rule. It reads the same tables as the token. It needs `ROLE_READ`;
everybody can ask about themselves. On screen: Settings, Team, Access.

Field workers, their phones and the PIN sign-in: `FIELD_WORKERS.md`.

## Not built yet

Scopes in the other applications, roles for a person's own records only, delegation, warnings when one person gets both sides of a payment, access reviews, a list of external people, and an accepted handover of ownership.
E6 also proposed splitting `EXPENSES_ADMIN` into payout and policy; it still covers both and belongs to the Owner.
