# The approval engine

Payables, Expenses, Supply Chain, Fuel, Invoicing, Projects, Creative and Internal Audit ask one engine (`approvals`) who must approve.

## Two at the same moment

Before V1556 each of two approvers read the steps before the other had saved. With "everybody must approve", 137 of 200 test requests stayed open for ever. With "one is enough", some finished twice.

- `actOnStep`, `actOnPublicStep` and `resubmit` now lock the request and read it and its steps again before they decide.
- The second person is told "Someone else just acted on this" (409, `APPROVAL_CLASH`). The same person twice: "You already acted on this" (409, `ALREADY_ACTED`).
- The lock is waited for at most 5 seconds: "Someone else is busy with this approval. Try again in a moment." (409, `APPROVAL_BUSY`).
- A finished request cannot be finished again, so completion is published once.
- `version` on both tables is a second guard.
- No caller contacts anything outside while it holds the lock: emails are queued or sent on another thread.

## Rules

A rule can ask for a permission (`ROLE`) or a person (`USER`). `MANAGER_OF_SUBMITTER`, somebody outside the company, and an unknown type are refused when the rule is saved: nobody could approve them, or the rule would be skipped and everything approved.

Settings, Security, **Documents without an approval rule** shows what the engine asks nobody to approve. The list of kinds is `AutomaticApprovals.TYPES`; `DocumentTypesAreListedTest` fails when a module adds one.

## Listeners, called twice

| Listener | Same event twice, one after the other | A "rejected" event that comes late, after the document was sent in again |
|---|---|---|
| Payables: bill | safe | safe since V1557: it looks at the latest request |
| Payables: supplier credit note | safe | safe, a rejected one is final |
| Expenses: claim | safe | **not safe: the new submission is rejected** |
| Fuel: purchase order, requisition | safe | **not safe: back to draft** |
| Fuel: price | safe | safe, a rejected one is final |
| Invoicing: credit note | safe | safe, a rejected one is final |

A late event is possible: Spring Modulith sends unfinished events again after a restart. The remedy is to compare the request in the event with the document's latest request.

Every listener also only logs an error. If it fails, the request is approved and the document still waits.

Expense claims, customer credit notes and supplier credit notes have no version and no lock. Two servers that handle the same event at the same moment are stopped only by the version of the invoice or bill and by the ledger's keys; an expense notification can go out twice.

## Known gaps, not changed

- **Nobody can approve Fuel documents or the Internal Audit report in HandyFlow.** Comments speak of `/api/v1/approvals/steps/{id}/approve`; that endpoint does not exist. Without a rule Fuel is approved automatically; with a rule it waits for ever. The audit report always waits.
- **Purchase orders and change orders can have one approval step only.** Their services undo everything when the request is not finished after one approval, so a rule with two steps never completes.
- There is no screen to make approval rules, only the endpoints.
- `approval_steps` has no company column, so row-level security does not cover it. The engine checks the company through the request.

## Stuck requests

`APPROVALS_STUCK.sql` reads only: finished but still open, impossible to approve, unusable rules, and documents that were approved twice. Nothing is completed without the owner's approval.

## Undo

The columns may stay. Going back to the older code brings the fault back.

## A document that decides itself who may approve

"Not whoever prepared it" and "not whoever approved the step before" are fixed when a request starts, and never give way. A company with one or two people could therefore not finish two steps. A module can answer the question itself (`ApproverRule`), at the moment somebody approves and on every route. Payables does, for bills (docs/ap/PAYMENT_CONTROLS.md). For its documents the two fixed rules are not used.
