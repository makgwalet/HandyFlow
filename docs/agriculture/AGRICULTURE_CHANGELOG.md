# Agriculture module changelog (patches)

## 0785: P0 verification and guard test

- **Verified (report):** `AGRICULTURE-P0-VERIFICATION-2026-12-17.md`. Routes, change permissions and tenant scoping hold; idempotency exists on the platform but is not used by the app; per-user farm scope and granular permissions do not exist; the app's offline queue has the gaps listed there.
- **Test added (unrun in Maven):** `AgriculturePermissionAndTenantGuardTest`: every route asks for an AGRICULTURE permission, no change is open to read-only, every repository query is tenant-scoped.
- **Ran here:** the test through a stand-in harness (3 pass; two deliberate breaks failed it as intended).
- **No behaviour change.**

## 0786: HandyFarm app offline queue fixes

App only (`HandyFlow-Apps/handyfarm-offline-increment/handyfarm`, still Expo 52). No server change, no change to what the server accepts.

- **No double records.** Each queued write gets a key (`Idempotency-Key`) before the first try. The first live try sends it; if no reply comes back the write is queued with the same key and the replay sends it again. The platform's existing idempotency filter then recognises the repeat. Rows queued before this patch use their own id as the key (column added on start-up for existing installs).
- **One sync at a time.** A second call while one is running returns at once.
- **Sends by itself.** At app start, every 30 seconds while open, and when the app comes back to the front. Previously only a tap on the sync bar.
- **Honest alert text** on the record-weight screen.
- **Lost signal is not a failure.** No reply, or a 401, leaves everything waiting and stops the run. 5xx, 408, 429 and 409 keep that write waiting and carry on. Other refusals (400, 403, 404, 422) mark that write FAILED; FAILED writes are never replayed by themselves. Before, a lost signal marked the row FAILED and FAILED rows were retried forever.
- **Tests:** a jest setup (`jest-expo`) and 16 tests: key kept and reused, key sent on the live try, offline vs busy vs refused, single run, auto sync timing.
- **Ran here:** the 16 tests pass; `tsc --noEmit` is clean; three deliberate breaks (key header removed, offline treated as refusal, single-run guard removed) each failed the right tests.
- **Not run:** a real phone, the real `expo-sqlite`, `expo-crypto` or `expo-secure-store` (mocked); the app was not started. The server filter keeps keys 48 hours and replays a stored 4xx reply, so a corrected resubmission needs a new key (a new edit makes a new write, so it gets one).
- **Not changed:** only two flows (animal weight, group weight) use the queue; the rest still need a connection. No screen yet lists refused writes (the count is available from the hook).
