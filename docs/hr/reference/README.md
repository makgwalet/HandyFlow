# HR reference (generated)

| File | Generated from | Contents |
| --- | --- | --- |
| `HR_API_REFERENCE.md` | `@RequestMapping`, verb mappings and `@PreAuthorize` in `hr/api` and the portal controller | Every endpoint with its right |
| `HR_TABLES.md` | `CREATE TABLE` and `ADD COLUMN` in `db/migration` for `hr_*` | Tables, the migration that created them, columns |
| `HR_CODE_MAP.md` | Class comments in `hr/` | What each class is for |

Regenerate whenever endpoints, tables or class comments change. The generator scripts are small Python programs that read the sources; they are not in the repository today (add them under `tools/` if you want the regeneration to be repeatable). Until then, treat these files as a snapshot "as of patch 0934" and check the code when in doubt. Narrative documents (`HR_01` to `HR_18`) are written by hand and must be updated with each patch that changes behaviour (see `HR_00_INDEX.md`).
