# Where CVs are kept (31 December 2026, V1544)

New CVs go to the shared document store. With its default setting (`file-storage.provider=database`) that is the PostgreSQL database, so every server opens the same CV and every backup of the database holds it. Before V1544 a CV was a file in a folder on one server (`./data/cv-storage`, counted from where the server was started).

| Setting | Values | Meaning |
|---|---|---|
| `CV_STORAGE_PROVIDER` | `store` (default), `local` | Where new CVs go. A CV is always read from where it is, so changing this never hides one |
| `CV_STORAGE_LOCAL_PATH` | a folder | The old folder. Read until its CVs are moved |
| `CV_MOVE_OLD` | `off` (default), `check`, `move` | What a server does with its old folder when it starts |
| `DOCUMENT_STORE_ENCRYPT` | `false` (default), `true` | Encrypts new files. Back up the encryption key first |
| `DOCUMENTS_SCAN_PROVIDER` | `none` (default), `clamav` | **With `none` nothing is scanned for viruses.** `documents.scan.required=true` refuses what could not be scanned |

## The move
1. Release V1544 with `CV_MOVE_OLD=off`. Upload a CV and open it.
2. **On each server, copy the CV folder to a safe place**, and make a backup of the database. The CVs make the database larger.
3. Start each server with `CV_MOVE_OLD=check`. It counts and changes no CV. The log line starts with `[CV move] Check only`.
4. Start each server with `CV_MOVE_OLD=move`. Each CV is copied, read back, compared by size and hash, and only then deleted from the folder. It can be stopped and repeated.
5. Run the two queries below. When a server says `MISSING` for a file that another server has, that server moves it when its turn comes.
6. Set `CV_MOVE_OLD=off`. Delete the safe copies when you are satisfied: they hold personal details too.

```sql
-- The counts
SET app.rls_bypass = 'on';
SELECT status, count(*), pg_size_pretty(sum(size_bytes)) AS size, count(old_deleted_at) AS old_file_deleted FROM rec_cv_moves GROUP BY status;

-- The applicants whose CV is missing (MISSING) or was left where it was (LEFT), with the reason
SELECT t.name AS company, a.first_name, a.last_name, a.email, a.created_at::date AS applied, m.status, m.detail
FROM rec_cv_moves m JOIN rec_applicants a ON a.id = m.applicant_id AND a.cv_url = m.old_reference JOIN tenants t ON t.id = m.tenant_id
WHERE m.status IN ('MISSING', 'LEFT') ORDER BY t.name, a.last_name;
```

The log also counts files in the folder that belong to no applicant. These are CVs that were replaced by a newer one: until V1544 the old file was never deleted, not even when the person was removed. The move does not touch them. Because they are personal details without a purpose, delete them once the move is done.

## Going back
Set `CV_STORAGE_PROVIDER=local` to write new CVs to the folder again; those in the store still open. After reverting the code, CVs in the store do **not** open, so do that only before the first upload.
