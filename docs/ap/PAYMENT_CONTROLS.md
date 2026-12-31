# Accounts Payable: who may do what, and the stricter payment checks (V1557)

## The one check

`ApPaymentCheck` runs when a batch is released, when its bank file is taken, when it is confirmed as paid, and when a single bill is paid.

| It asks | Refused with |
|---|---|
| The bill is approved, not cancelled, not being cancelled | `BILL_NOT_APPROVED`, `CANCEL_WAITING` |
| The bill still owes what will be paid | `BATCH_AMOUNTS_CHANGED` |
| The supplier has bank details | `BANKING_MISSING` * |
| A second person checked them | `BANKING_NOT_CHECKED` |
| Supply Chain does not hold the supplier | `PAYMENT_HELD` |

\* Only with the stricter checks. Without them the last three rows are asked for release and bank file only, as before.

## Who may do each step

| Step | Right | Not |
|---|---|---|
| Approve | AP_APPROVE | who captured it; who gave the earlier approval; with the stricter checks also who changed the amount, VAT, supplier, bill date or due date |
| Reject, with a reason | AP_APPROVE | anybody with the right may |
| Pay one bill | AP_PAY | who captured it |
| Check bank details | AP_SUPPLIER_BANKING | who entered or changed them |
| Release a batch | AP_PAY | who made it |
| Take the bank file | AP_PAY, after the release (stricter checks) | |
| Confirm as paid | AP_PAY, after the release (stricter checks) | see the setting below |

A bill made from a recurring template counts, with the stricter checks, as captured by whoever last changed the template's amount, or else by whoever made the template. Before, it counted as captured by nobody.

### Companies with one or two people

The rule is the same for every approval (`ApDutyRules.whoMay`): somebody who did none of the earlier steps. If there is nobody, the person whose own last step is the longest ago. So there is always somebody, and with two people each checks what the other did. Every use of this is written to the audit trail as `SOLE_APPROVER_SELF_APPROVAL`, like the other one-person exceptions.

Before V1557 a company with one or two people **could not approve a bill of R10 000 or more at all**: that takes two approvals, and the approval engine refused the only people who were left. Accounts Payable now answers this itself (`ApproverRule`), also in the Approvals inbox. Other documents with two steps still have the old behaviour.

## The switch

| | |
|---|---|
| Off | As before V1557, except: a bill that is not approved or is cancelled never gets into a bank file, everything is recorded, Reject works, and small companies can finish two approvals |
| On, by a company | Payables, EFT batches, *Switch them on* (AP_APPROVE and AP_MANAGE). The panel first lists suppliers that are owed money and have no checked bank details |
| On for everybody | `AP_PAYMENT_CHECKS_FROM=2027-01-18`: from that day, whatever the company chose |

A company cannot switch them off, because one person could then switch them off and pay alone. HandyFlow does it, during the two weeks:

```sql
INSERT INTO ap_payment_check_changes (tenant_id, strict, reason) VALUES ('<company id>', FALSE, '<who asked, and why>');
```

`AP_CONFIRMER_DIFFERS_FROM` is `NONE` (now), `RELEASER` or `RELEASER_AND_MAKER`. It works only with the stricter checks. The owner decides.

## What is recorded

- `ap_bill_events`: each change of a bill with old and new values, approvals, rejections and cancellations, with the reason. The database refuses to change or remove a row. Payments are in `ap_bill_payments`.
- On the batch: who released it, who last took the bank file, when, its SHA-256 and how often. Every time it was taken is in the audit trail (`AP_BATCH_EXPORTED`). To compare a file: `certutil -hashfile eft-EFT-0001.csv SHA256` on Windows.

Changes made before V1557 were not kept, so they do not stop anybody from approving.

## Rejecting

`POST /api/v1/ap/bills/{id}/reject` with a reason of 5 to 500 characters. It goes through the approval engine, so it is kept with the approvals. The bill can be corrected and approved after that. An approved bill is cancelled, not rejected. A late message about an old rejection changes nothing.

A bill that somebody already approved in the Approvals inbox, and that waits for a second approval, can no longer be changed (`APPROVAL_STARTED`): reject it first.

## Billing rights

BILLING_READ and BILLING_MANAGE open nothing in Payables any more. `BILLING_ACCESS_TO_PAYABLES.sql` lists who had access through them only: give those people AP_READ or AP_MANAGE, or leave it, on purpose.

## Proposal: one inbox for everything that waits (not built)

**Why.** A person who may act has to look in several places: Approvals shows only documents that already have a request, and a new supplier bill has none until the first person approves it. Cancellations, bank details to check, batches to release and to confirm, and payment reversals are not in it at all.

**What.** One page, *Waiting for you*, and a number in the menu. Each row: what it is, for how much, who asked and when, and a link to the item. Decisions stay on the item's own page, so each module keeps its own rules.

**How.** A small interface in `approvals`, answered by each module:

```java
interface WaitingItems { List<WaitingItem> forPerson(TenantId tenant, UUID person, Set<String> rights); }
record WaitingItem(String module, String kind, UUID id, String title, BigDecimal amount, String askedBy, Instant since, String link) {}
```

No new table and no copy of the state, so it cannot be out of date. Payables answers with the same code as "who may act next". One module that fails leaves its rows out and says so. The daily email could use the same list later.

| Step | Content |
|---|---|
| 1 | The interface, the page, Payables (approve, agree to cancel, check bank details, release, confirm) and the existing approval requests |
| 2 | Payment reversals and correcting journals; Supply Chain bank changes; Expenses |
| 3 | The other modules, and a reminder after some days |

**To decide:** whether a person also sees what waits for others; after how many days somebody is reminded.

## Tests

`PayAloneIntegrationTest` (small companies first, then one person who is refused at every step), `BatchConfirmerIntegrationTest`, `PayablesIntegrationTest`, `ApDutyRulesTest`, `ApPaymentSettingsTest`, `ApControllerDutiesTest`.
