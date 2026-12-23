# Warehousing generated references

Snapshot as of patch 0938 (later patches add `GET /lots/{id}/trace` from 0944 and the finer rights from 0940 and 0941; regenerate before relying on the counts), produced by reading controllers (`@RequestMapping`, verb mappings, `@PreAuthorize`), migrations (`CREATE TABLE`, `ADD COLUMN`) and class comments. The generator scripts are not in the repository. Treat the files as a guide and check the source for the final word.

| File | Contents |
| --- | --- |
| `WHSE_API_REFERENCE.md` | 220 endpoints in 32 controllers with the right each needs |
| `WHSE_TABLES.md` | 48 `whse_*` tables |
| `WHSE_CODE_MAP.md` | Classes by package |
