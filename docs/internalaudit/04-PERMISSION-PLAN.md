# Internal Audit: permission plan

Today there are five permissions (see [03](03-ENDPOINTS-AND-PERMISSIONS.md)). This document lists the split proposed in the product plan, which parts ship first, and the separation rules that go with them. Proposed keys are not in the repository until a patch says so.

## Separation rules (target)

| Action | Rule | Status |
|---|---|---|
| Review a workpaper | Not the person who prepared it | In place (0382) |
| Sign off a workpaper | Not the preparer, not the reviewer | In place (0382) |
| Approve an annual plan | Not the person who created it, unless a reason of 10 to 300 characters is recorded | In place (0384) |
| Override a risk score for an area in an approved or active plan | Needs `AUDIT_ADMIN` (403 `OVERRIDE_AFTER_APPROVAL` otherwise). Every override is recorded with before and after | In place (0384) |
| Validate an action plan | Not the owner | Already in place |
| Approve a report | Approver is a named person through the approvals engine | Already in place |
| Approve a risk acceptance | Not the risk owner | Not built (stage D) |
| Verify remediation | Not the action owner | Already in place for validation |
| Investigation access | Named on the case | Already in place |

A waiver for a one-person team needs `AUDIT_ADMIN`, a written reason of 10 to 300 characters, and is written to the audit trail.

## First split (patch 0385, migration V1096, in place)

New permissions. The first two are granted to every role that holds `AUDIT_MANAGE`, the last two to every role that holds `AUDIT_ADMIN`, so nobody's access changed:

| New permission | Covers |
|---|---|
| `AUDIT_WORKPAPER_REVIEW` | Mark a workpaper reviewed or signed off |
| `AUDIT_PLAN_APPROVE` | Approve an annual plan |
| `AUDIT_RISK_OVERRIDE` | Override a calculated risk score |
| `AUDIT_EVIDENCE_READ_LOG` | See the access log of workpaper files |

The endpoints accept the new permission **or** the old one (`AUDIT_MANAGE` or `AUDIT_ADMIN`), so existing roles keep working. On the workpaper status endpoint the new permission lets a person review and sign off only; preparing and reopening still need `AUDIT_MANAGE` (403 `ACTION_NOT_PERMITTED`). Giving someone only `AUDIT_WORKPAPER_REVIEW` plus `AUDIT_READ` makes a reviewer who cannot prepare. A later patch removes `AUDIT_MANAGE` from roles by a guarded script, as was done for the Accountant module.

## Remaining target families

Taken from the product plan and to be added in later patches: configuration and methodology; universe; risk assessment; planning; engagements; programmes; workpapers; evidence (upload, classify, share, restrict, export); findings; actions (assign, verify, close, reopen, risk acceptance); reports (draft, review, approve, issue, distribute); committee; quality; investigations; external sharing; integrations.

## Scopes (target)

Tenant (in place), engagement assignment, legal entity, branch, department, confidentiality class, external share grant. None except tenant are enforced today.
