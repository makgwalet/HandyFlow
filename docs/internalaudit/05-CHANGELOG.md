# Internal Audit upgrade: changelog

| Patch | Migration | Change |
|---|---|---|
| 0381 | | This documentation set |
| 0382 | | Workpaper separation of duties: the preparer cannot review, neither preparer nor reviewer can sign off (409 `SEGREGATION_OF_DUTIES`). An audit administrator can record an exception with a reason of 10 to 300 characters; it is written to the audit trail as `WORKPAPER_SEPARATION_WAIVED`. The Engagements screen asks administrators for the reason when the rule stops them. |
