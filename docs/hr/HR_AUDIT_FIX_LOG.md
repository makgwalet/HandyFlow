# HR and Payroll audit: fix log

Source: "HR and Payroll Module Audit", 7 Dec 2026 (branch `feat/theme-token-phase0`, commit `a89f28d5`).
This file tracks which audit items are done, in which patch, and what is still open. Nothing here is a legal, tax or
standards-conformity claim: tax and labour points still need a payroll or labour adviser before release.

Owner decisions so far (21 Dec 2026): payroll safety block first; a pay run **refuses** weekly or fortnightly employees until
pay groups exist, and names them; a second run for an overlapping period is **refused**; the 31 Dec access cut-off gets its
own small patch first.

| Audit item | Status | Patch |
| --- | --- | --- |
| 3.7 Legacy payroll access ends 31 Dec; server-local date | Done: roles that lose access are listed live for payroll admins; date is South African time | 0866 |
| 3.11 `LocalDate.now()` without a zone | Done for all HR code (one helper, `BusinessTime.sastToday()`) | 0866 |
| 2.2 Two runs for one period | Open | next |
| 2.1 Pay frequency ignored | Open (refuse non-monthly first, pay groups later) | next |
| 3.1 Pension and medical not prorated | Open | next |
| 3.8 Run warnings not stored | Open | next |
| 3.10 Reflection in `createPayRun` / `HrService` | Open | next |
| 2.4, section 4 Permissions | Open | |
| 2.3 Self-service My pay and My leave | Open | |
| 2.5 Tax year 2028 | Open: needs SARS tables (Budget, late Feb 2027) | |
| 2.6 Parental, study leave pay rules | Open | |
| 2.7 Encrypt sensitive columns, retention | Open | |
| 2.8 iText to HtmlPdfDocumentRenderer, sections 5 and 6 | Open | |
| Everything else in sections 3, 7, 8 | Open | |
