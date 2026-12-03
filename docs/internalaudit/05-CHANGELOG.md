# Internal Audit upgrade: changelog

| Patch | Migration | Change |
|---|---|---|
| 0381 | | This documentation set |
| 0382 | | Workpaper separation of duties: the preparer cannot review, neither preparer nor reviewer can sign off (409 `SEGREGATION_OF_DUTIES`). An audit administrator can record an exception with a reason of 10 to 300 characters; it is written to the audit trail as `WORKPAPER_SEPARATION_WAIVED`. The Engagements screen asks administrators for the reason when the rule stops them. |
| 0383 | V1095 | Workpaper files get a SHA-256 fingerprint (filled in for existing files; unreadable ones stay empty and report "not recorded"). Downloads check it and refuse a changed file with 409 `INTEGRITY_FAILED`. New endpoints: `GET /workpaper-files/{id}/integrity` (`AUDIT_READ`) and `GET /workpaper-files/{id}/access-log` (`AUDIT_ADMIN`). Downloads and checks are written to a new append-only table `audit_workpaper_access_log`. Uploads whose content is not valid base64 are now refused with 400 `INVALID_FILE`. Storage still sits in the database row; moving it to Documents is a later patch. |
