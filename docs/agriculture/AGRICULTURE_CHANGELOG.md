# Agriculture module changelog (patches)

## 0785: P0 verification and guard test

- **Verified (report):** `AGRICULTURE-P0-VERIFICATION-2026-12-17.md`. Routes, change permissions and tenant scoping hold; idempotency exists on the platform but is not used by the app; per-user farm scope and granular permissions do not exist; the app's offline queue has the gaps listed there.
- **Test added (unrun in Maven):** `AgriculturePermissionAndTenantGuardTest`: every route asks for an AGRICULTURE permission, no change is open to read-only, every repository query is tenant-scoped.
- **Ran here:** the test through a stand-in harness (3 pass; two deliberate breaks failed it as intended).
- **No behaviour change.**
