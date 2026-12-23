# Insurance Brokerage: operations runbook

For the person running the platform. Nothing here has been exercised against a live system by the authors of this document; checks are described, not performed.

## 1. What runs

| Part | Where | Notes |
| --- | --- | --- |
| API | Platform service, `/api/insurancebrokerage/**` | 160 endpoints (`reference/IB_API_REFERENCE.md`) |
| Public client page API | `/api/public/brokerage-client/{token}` and `.../documents/{docId}` | No sign-in; rate limited |
| Daily job | `InsBrokNotificationScheduler`, 10:30 SAST | Expiry reminders and EXPIRED marking |
| Database | 41 `insbrok_*` tables | Flyway-owned |
| Files | Policy documents through the platform file storage | Private until shared |
| Ledger | Accounting module (`AccountingFacade.postOnceOrRecord`) | Only commission invoices, payments and credit notes post |

No module-specific server property or environment variable exists. The shared encryption key (`ENCRYPTION_KEY`) is a platform concern; losing or changing it without a migration makes encrypted platform data unreadable, so keep it in the secrets store, never in the repository.

## 2. After a deployment

1. Flyway applies new `V*insbrok*` migrations; all are safe to run twice.
2. Confirm the service starts and the module screens open.
3. Open one policy, one invoice and the Income report as an admin.
4. If a new patch changed a setting, check the settings card (`IB_08`).

## 3. Common situations

| Symptom | Likely cause | What to do |
| --- | --- | --- |
| "Not found" on a client or policy | Adviser or branch access is on and the client is not the person's | Check adviser or branch; give VIEW_ALL only deliberately |
| A policy would not activate | No commission rate on the policy or client (company invoices clients) | Set a rate, then activate |
| Activated but no invoice | Zero premium, or "client invoice on activation" is off | Expected; history says why |
| Invoice raised but no ledger entry | A required account is missing, or the posting failed | The failure is recorded for the accountant: create the account and post by hand, then dismiss the notice |
| Payment refused as a repeat | Same amount, same invoice, within 2 minutes | Intentional; wait or check the first was recorded |
| Payment refused for the bank account | Account not linked to the ledger | Link it, or record without a bank account |
| Credit note refused | Reason under 5 characters or holds 13 digits; amount over what is owing; invoice still draft | Fix the entry |
| Cancel failed with credit-on-cancel on | A credit note could not be raised (any failure rolls the whole cancel back) | Read the message; fix the cause or turn the setting off and credit by hand |
| Statement CSV rejected | More than 500 lines, or a bad amount | The file is checked first and nothing is added; split or correct it |
| Statement line has no suggestion | Policy number matched none or several open expected commissions | Match by hand |
| Cannot reopen a statement | By design | Add a new statement or note |
| Client says the link does not work | Expired, revoked or mistyped (all look the same) | Make a new link |
| Client link shows no fees | Link was made without "Show fees" | Make a new link with it ticked |
| No reminder e-mails or notices | Job did not run, or the policy was already past a stage | Check platform scheduler logs for the 10:30 run |
| Policy marked EXPIRED | Day after end date with no renewal | Reinstate or renew as the business decides |
| Adviser statement shows nothing | No recorded income that month, or no split credits them | Check statements, client payments and splits |
| Income report shows "no profit" | By design: income only | Use the accounting module for costs |

## 4. Incidents

- **A client link was sent to the wrong person:** switch it off at once (Client link panel); make a new one. The history records the switch-off. Un-share any file that should not be shared.
- **Sensitive data typed into a note:** the system refuses 13 digits in a row in free text, but other sensitive details can still be typed. Correct the entry; history holds only counts and short facts. Report to the brokerage's information officer.
- **Wrong rate or split:** agreements and splits are never edited; add the correct one with the right start date. Past income is **not restated**, except that a split that starts on a past date changes how income from that date is credited by adviser.
- **Credit note raised in error:** credit notes cannot be changed or deleted. Speak to the accountant about reversing it in the ledger.
- **A suspected breach of personal information:** follow the brokerage's own incident procedure; this document makes no legal claim about notification duties.

## 5. Backups and retention

The module relies on the platform's database backups. It never deletes history, credit notes, statements, closed records or advice records. Policy documents can be deleted by managers; the history keeps the document type only.

## 6. Monitoring suggestions (not built in)

Daily job completed; ledger "post by hand" notices cleared monthly; count of invoices to review; clients with no adviser when adviser access is on.
