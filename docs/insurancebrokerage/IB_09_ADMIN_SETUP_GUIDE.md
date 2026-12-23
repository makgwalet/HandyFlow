# Insurance Brokerage: administrator set-up guide

For the person who switches a brokerage on. Where a choice touches tax, insurance regulation or labour, take it to the brokerage's own adviser first.

## A. Module and rights

1. **Activate the module** (module key `insurancebrokerage`) for the company. (Catalogue price and activation for the module are an open owner question.)
2. **Grant roles:** READ for view-only staff, MANAGE for advisers and administrators who run the day, ADMIN for the person who sets the company up. Grant `INSURANCEBROKERAGE_VIEW_ALL` **deliberately** to managers who must see every client when adviser or branch access is on; staff need to sign in again after a role changes.
3. Decide **who may open the Income report** (ADMIN or VIEW_ALL only).

## B. Settings card (Commission screen, admin)

1. **VAT on commission:** leave at 0 until the brokerage's tax adviser confirms. It affects new invoices only.
2. **Client invoice on activation:** decide with your accountant whether clients are invoiced for commission. On by default; turning it off keeps expected commission and stops invoices.
3. **Credit on cancel:** decide whether a cancelled policy should automatically credit what clients still owe. Off by default.
4. **Adviser access:** turn on once every client has an adviser (the settings card shows how many have none; those are visible to admins only).

## C. Lists and master data

1. **Insurers** (name, contact) and their **products** (name and cover type).
2. **Commission agreements** per insurer and cover with start dates (admin). To change a rate later: end the old, add the new.
3. **Stages, segments and branches** (Clients > Stages and segments), **lead stages**, **onboarding items** per client type. Nothing is pre-filled.
4. **Branches** (optional): create branches, assign each person and client one, then switch branch access on.
5. **Representatives** and their training window (optional).
6. **Renewal look-ahead** (default 90 days).

## D. Clients and policies

1. **Add clients** (individual or commercial) with a default commission rate; set each client's **adviser** (admin).
2. Run **onboarding** where the company uses it; remember an unfinished checklist never blocks a policy.
3. **Policies:** quote → bind (insurer policy number) → activate. Check the expected commission and the invoice.
4. **Splits:** set a policy's adviser split where income is shared (admin).

## E. First month (practice company first)

1. Activate a test policy: confirm the expected commission, the invoice (VAT, due date), and the **Accounting** entries (`1100` receivable, `4000` revenue, `2100` VAT output when VAT > 0). If accounts are missing, create them or expect "post by hand" notices.
2. Record a payment **with** a bank account and **without** one; check the ledger.
3. Issue a credit note on a test invoice; check the reversing entry.
4. Type or upload an **insurer statement**; match lines; close it.
5. Cancel a test policy with credit-on-cancel on and off.
6. Make a **client link**, open it logged out, share a file, switch the link off.
7. Open the **Income** report and an **adviser statement** as an admin and as an ordinary adviser.

## F. Recurring work calendar

| When | Task |
| --- | --- |
| Daily (automatic, 10:30) | Expiry reminders and EXPIRED marking |
| Daily | Work the **Renewals** list; record outcomes |
| As statements arrive | Add statement lines, match, close; record clawbacks on charge backs |
| Monthly | Review **invoices to review** (cancelled or lapsed policies), send credit notes where agreed, run the **adviser statements** |
| Monthly or quarterly | Income report by insurer, client, adviser, branch |
| Annually | Review agreements and rates; representatives' end dates and training; client link and onboarding practices |
