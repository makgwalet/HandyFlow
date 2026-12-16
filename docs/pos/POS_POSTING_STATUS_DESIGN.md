# POS ledger and stock hand-off — design (phase 1B-4)

Status: design only. No code changed by this document.

**This changes the plan in two earlier documents.** `POS_ENGINE_ARCHITECTURE.md` and the roadmap proposed a general transactional outbox (`pos_outbox`) for stock and ledger events, with a failed-events screen. Having read the code again, I recommend **not building that now**, and a smaller thing instead. The reasons are in section 3. Please say if you want the outbox anyway.

## 1. How the hand-off works today

| Event | How it happens | Failure behaviour |
|---|---|---|
| Stock out on a sale, stock back on refund or void | Inline, in the sale's own database transaction, through the stock port (POS stock or the Supply Chain facade). The facade is all-or-nothing and idempotent by sale id | The sale is refused (insufficient stock) or rolled back. Nothing is half done |
| Sales journal | One journal per cash session, posted by `postSessionSalesJournal` after the session is closed, with a posting key `pos:session-closed:<session id>`. Accounting keeps a failure queue ("Posting problems") and `postOnceOrRecord` is idempotent by key | Missing accounts are recorded in that queue by `ledgerNotPosted`. **Any other exception is only written to the log** (the `catch (Exception e)` at the end), and a tenant without Accounting is skipped silently |
| Re-post | `POST /pos/cash-sessions/{id}/repost-journal` (POS_MANAGE), safe to repeat | |

## 2. What is actually wrong

- **G-1 A failed post can vanish into the log.** If the account lookup or the posting throws, the cash session is closed, no journal exists, and nothing in Accounting's queue says so.
- **G-2 POS cannot say which sessions are not in the ledger.** There is no status on the session, so a manager cannot see "closed Tuesday, never posted" without comparing against Accounting by hand.
- **G-3 A skipped post is silent.** A tenant without Accounting is skipped, which is right, but nothing records that it was skipped on purpose.
- **G-4 Voids after a session closes and cost of sales are not in the ledger at all** (known, listed in earlier documents). This design does not fix them; it makes the first of them visible.

## 3. Why not an outbox now

- **Stock must stay synchronous.** OD-08 (answered): a sale that would take stock below zero is refused. That check and the deduction have to happen in the same transaction as the sale. An outbox would make stock eventually consistent and turn a refusal into an after-the-fact problem.
- **The ledger already has the pieces an outbox would build**: idempotency by key, a failure queue, and a repost button. Duplicating them in POS creates two queues that disagree.
- **An outbox earns its keep when there is an asynchronous consumer** (offline sales syncing later, a loyalty or CRM subscriber, an external accounting system). None exists yet. It is the right tool for Phase 3 (offline cash), and the status column below is a stepping stone that keeps working then.

## 4. What this phase builds instead

1. **A ledger status on each cash session** (`journal_status`): `NOT_DUE` (open, or nothing to post), `POSTED`, `SKIPPED` (tenant has no Accounting), `FAILED` (with a short `journal_error` and `journal_attempted_at`). Set by the posting step itself, in the same transaction as the close or the repost.
2. **Close G-1**: every failure in `postSessionSalesJournal`, including unexpected exceptions, sets `FAILED`, writes the reason, and is recorded in Accounting's queue with `recordPostingFailure` using the same key, so there is one place to fix it. The session still closes (a failed ledger post must not block closing a till); that behaviour is unchanged.
3. **A "needs attention" list** for managers: `GET /pos/attention` (POS_MANAGE) returning closed sessions with `FAILED` status, and optionally closed sessions with a variance above critical that nobody has approved (the existing alert data). Each row links to the session and offers the existing "Post again".
4. **A small screen**: a "Needs attention" banner on the POS page for managers, with the count and a list in a dialog.
5. **No change to stock**, no new table beyond columns on `pos_cash_sessions`.

Existing closed sessions get `journal_status` empty. The list treats empty as "unknown" and does not guess; a one-off "check" action is not built (it would need an Accounting lookup by key that does not exist; see P-2).

## 5. Rules (pure) — `PosPostingRules`

- Status after a post attempt: nothing to post → `NOT_DUE`; Accounting skipped → `SKIPPED`; posted or already posted → `POSTED`; any exception or unbuildable posting → `FAILED` with a message cut to 500 characters.
- A repost of a `POSTED` session changes nothing (idempotent by key, as today) and keeps `POSTED`.
- A `FAILED` session stays listed until a repost succeeds.

## 6. Data (one migration, re-runnable)

`pos_cash_sessions`: `journal_status VARCHAR(10)` (null for old rows, check for the four values), `journal_error VARCHAR(500)`, `journal_attempted_at TIMESTAMPTZ`; a partial index on `(tenant_id) WHERE journal_status = 'FAILED'`.

## 7. Patch plan

| Patch | Content | Behaviour change |
|---|---|---|
| 1B-4a (done in 0681) | Migration, entity fields, `PosPostingRules` with tests; `postSessionSalesJournal` records status and records every failure in Accounting's queue | A closed session shows its status; failures that used to be log-only are now also in the Accounting queue. No change to closing |
| 1B-4b (done in 0682) | `GET /pos/attention`, permission-table row, service and tests | New read route |
| 1B-4c (done in 0683) | Banner and dialog on the POS page for managers, with "Post again" | New screen part |

## 8. Open points (defaults applied unless you say otherwise)

| ID | Question | Default |
|---|---|---|
| P-1 | Build the general outbox anyway? | No (section 3); revisit with offline in Phase 3 |
| P-2 | Add an Accounting lookup "was key X posted?" so old sessions can be classified | Not now; old sessions stay "unknown" |
| P-3 | Who sees the attention list? | POS_MANAGE and POS_ADMIN |
| P-4 | Should a failed post also notify someone? | Not in this phase; the banner and Accounting's queue are the places. Notifications can reuse the existing alert path later |

## 9. Risks

- Recording a failure in Accounting's queue uses the same transaction as the close. If that write itself fails, the close must still succeed; it is wrapped so the session status is saved first and the queue write is best effort with a log line.
- The status is POS's belief about the post, not Accounting's. If someone reverses the journal in Accounting later, POS will still say `POSTED`. The list says "as last attempted", not "currently in the ledger".
