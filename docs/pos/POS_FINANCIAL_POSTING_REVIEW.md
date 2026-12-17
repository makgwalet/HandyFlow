# POS financial posting: review against the owner's guarantees (P-1 qualification, OD-05)

Status: review and design only. No code changed. Written 2026-12-17.
Nothing here is an accounting-standard, tax or audit opinion, and it does not say the posting is ready for production. It says what is guaranteed today, what is not, and what would close each gap.

## 1. What the owner asked for

"No general outbox" (P-1) is accepted, **but** financial integrations need: durable delivery, idempotency, retry handling and reconciliation, and must be strengthened before production financial posting if they lack these. OD-05 adds: idempotency by tenant, shift and posting type; a closed shift is not silently edited; corrections by adjustment or reversal; failed posts visible and retryable; shift closure and posting are separate states; and the journal must not hide differences between POS tender totals and settlements.

## 2. How a shift reaches the ledger today

1. A manager closes the shift. The close is saved in one database transaction.
2. Still inside that transaction, POS builds one journal for the shift (cash debit, revenue credit, VAT credit; net of refunds when that setting is on) and hands it to Accounting with the posting key `pos:session-closed:<shift id>`.
3. Accounting posts it in a transaction **of its own**, so a failed post never undoes the close. A success closes any open failure for that key. A failure is saved in Accounting's posting-problems queue together with the journal request.
4. POS records the outcome on the shift: POSTED, NOT_DUE, SKIPPED (no Accounting) or FAILED, with the reason.
5. A person can post again from POS ("Post again") or retry from Accounting's queue. Both go through the same key.

## 3. The four guarantees, checked

| Guarantee | Today | Verdict |
|---|---|---|
| **Idempotency** | Accounting finds an existing live journal for the key and returns it instead of posting again; a unique index on the source key backs it. A retry cannot create a second journal. | **Holds**, for one journal per shift. |
| **Durable delivery** | A failed post keeps the journal request in Accounting's queue, so it can be retried without POS. But **nothing records the intent to post before the post is tried**. If the app stops after the close commits and before the post runs, no failure exists anywhere and the shift has no status. 0708 now lists such shifts, but only by guessing from "closed with no record" and only for shifts closed after the first recorded attempt. | **Partly.** A crash window remains. |
| **Retry handling** | Manual only: "Post again", or Accounting's queue retry. There is no automatic retry, no attempt count on the shift, no backoff. After Accounting's queue posts a retry, **POS is not told**, so the shift can still show FAILED while the ledger already has the journal. | **Partly.** Manual works; status can go stale. |
| **Reconciliation** | The Ledger check (0706) groups takings by shift and by POS's own belief. It cannot see Accounting, and the shift stores **no amount** from what was posted. | **Weak.** It cannot tell "posted" from "posted, but the shift now totals something different". |

## 4. Findings

1. **A stale FAILED.** Accounting's queue retry does not update POS. The Ledger check and the attention banner can say "failed" for takings that are in the ledger. The reverse cannot happen, which is safer, but it is still wrong. Cause: POS cannot ask Accounting whether a key is posted. Fix: an additive read call on the Accounting facade (P1).
2. **The posted amounts are not kept.** Once a key is posted, a later "Post again" returns the existing journal without comparing amounts. If takings change after the post (a refund or void after close, or a re-close after a rolled-back close), the ledger keeps the old figures and nothing shows the difference. OD-05 says the journal must not hide differences. Fix: store what was posted on the shift and compare (P2).
3. **No record of intent.** The crash window above. Fix: save the shift as `PENDING` in the same transaction as the close (P5). A PENDING shift is then a fact, not a guess, and older PENDING shifts go to the attention list.
4. **The journal date is the day of the post**, from the server's default clock (`LocalDate.now()`), not the shift's date and not necessarily South African time. A repost a week later lands in that later week. The original shift date appears only in the description. OD-16 asks for the original date and the posting date to be kept apart. Fix: a setting to date the journal on the shift's closing day in South African time (P3), off by default because it changes ledger dates.
5. **Every tender is debited to the cash account.** Card and EFT takings that join a shift are debited to the "cash" account together with cash. OD-05 wants each tender identifiable. This is the per-tender journal (F2), which needs the clearing-account codes (Q4).
6. **After-close changes never reach the ledger.** A refund or void after the shift closed is not in the journal. The decision says corrections go by adjustment or reversal, not by editing; that needs an adjustment journal per refund, keyed by the refund (so it is idempotent), reviewed by someone authorised (P6).
7. **No automatic retry.** If the chart of accounts is fixed, nobody is prompted. The attention banner shows it, but only to someone looking. A scheduled sweep that retries a bounded number of times, then leaves the shift for a person, would help (P4). It must be off by default and count its attempts.
8. **The source type on the journal is "MANUAL".** A system posting is labelled as a manual entry, which makes it hard to filter. This is Accounting's field, so the change is a decision for Accounting (Q26).
9. **Settlements are not visible to POS.** "The journal must not hide differences between POS tender totals and settlements" needs a per-shift, per-tender totals view the accountant can compare with bank and card settlements. POS cannot see settlements and should not pretend to; it can provide the POS side clearly (P7).

## 5. What is not a gap

Accounting stays the authoritative ledger; POS builds no second ledger and keeps no balance. A posted journal is never edited in place. A failed post never undoes the close. Posting is idempotent per shift.

## 6. Proposed slices (each independently testable)

- **P1 (Accounting facade, additive):** `findPostedEntry(tenant, sourceKey)` returning the entry id, number, date, status and total, or empty. No behaviour change. POS then confirms "posted" from the source, shows the journal number, and a stale FAILED heals itself on the next look.
- **P2:** columns on the shift: posted entry id, posted total and VAT, posted at, attempt count. Filled when POS posts or confirms. The Ledger check and attention list show **"posted, but the shift now totals X"** when they differ. It never reposts or edits; a difference is for an accountant (P6).
- **P3:** setting `journalOnShiftDate` (off): date the journal on the shift's closing day in South African time.
- **P4:** setting `autoRetryPosting` (off): a scheduled sweep retries FAILED and old PENDING shifts a bounded number of times with growing gaps, counts attempts, then stops.
- **P5:** a `PENDING` journal status saved with the close. Needs a migration to widen the status check. Behaviour-preserving: it only adds a state that is replaced by the outcome a moment later.
- **P6:** adjustment journals for changes after close, keyed by refund or void, created as drafts for an accountant to review. This is also the catch-up path of OD-16 (R2).
- **P7:** per-shift, per-tender totals on the Ledger check for comparison with settlements.
- **Depends on:** F2 (per-tender journal) for finding 5.

## 7. Order

P1, P2, P5 first: together they close the stale status, the hidden difference and the crash window. Then P4, P3, P7. P6 with R2 and F2.

## 8. Questions

- **Q26:** may the POS journal use a source type other than MANUAL (an Accounting decision)? Default: leave it.
- **Q27:** retry limit and spacing for the automatic sweep. No default numbers are chosen here; the sweep stays off until set.
- **Q28:** should the journal date be the shift's day (P3) for new tenants? Default: off, so no existing ledger date changes.

## 9. Not verified

Read from the code only; nothing was run. I did not confirm whether Accounting refuses a post into a closed accounting period, whether anything after the post inside the close transaction can still fail and roll the close back (which would leave a posted journal for an open shift), or how the scheduled jobs elsewhere in the platform are configured.

## Build status (0717)

P1 (ask Accounting before calling a shift failed) and P2 (keep the posted journal id and total; show a later difference) are built. P5, P3, P4, P6 and P7 are not. Nothing here claims production readiness.

### P5 built (0718), and what it does not yet do

The shift is now saved as `PENDING` before the post is tried, and a shift still `PENDING` after 10 minutes joins the attention list. **Honest limit:** the post still runs inside the close transaction. Accounting commits its journal separately, but POS's own `PENDING` is committed together with the final outcome, so today it is replaced before anyone can see it. It becomes a visible fact only when the post is moved out of the close transaction or retried by a sweep (P4). The crash this review described (journal committed, close rolled back) is a different case: the shift stays open and a repeat close finds the existing journal by its key. P5 is therefore groundwork, not a fix that changes what a manager sees today.


P4 is built (0719): optional, off by default, with the limit and spacing left for the owner to set (Q27 answered as "your numbers, no default"). With it, a `PENDING` or `FAILED` shift is retried without a person, and one that runs out of attempts stays on the attention list.

P7 is built (0720): per-shift, per-payment-method totals on the Ledger check. Splits are not broken into legs.

P3 is built (0721): off by default; dates future entries on the shift's closing day (South African time). Whether Accounting refuses closed-period dates is still unverified.
