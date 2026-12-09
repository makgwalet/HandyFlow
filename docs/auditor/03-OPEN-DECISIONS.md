# External Auditor — open decisions

Defaults are my recommendation; say "use defaults" and I will apply them.

| # | Decision | Recommended default | Why it matters |
|---|---|---|---|
| D1 | **Is an audit firm a HandyFlow tenant?** Today the audited business is the tenant and the auditor is an outside portal user. Your plan has a firm workspace with staff, roles and many clients, some of which are not on HandyFlow | The firm is a tenant (so staff use normal HandyFlow login, roles and entitlements). An audit client is a record of the firm, optionally linked to a business tenant. The existing grant becomes the link between the two | Everything in steps B to G depends on this. It is the biggest choice |
| D2 | What happens to existing auditors and grants? | They keep working unchanged. A firm can later "claim" its existing grants. Nothing migrates automatically | Avoids breaking live engagements |
| D3 | Permission names: your plan uses both `EXTERNAL_AUDIT_*` and `AUDITOR_*` | `AUDITOR_*` for firm staff, `EXTERNAL_AUDIT_*` for the business side, keeping `EXTERNAL_AUDIT_INVITE` working | Avoid two overlapping sets |
| D4 | Order after step A | B (firm foundation) then C, D, E in the order of your plan's "first six" | |
| D5 | MFA for firm staff and portal users | Check what exists first (not audited); build only the gap | |
| D6 | Methodology templates: who writes the standard audit programmes and workpaper templates? | Start with blank templates the firm fills in; I do not write audit procedures or claim they meet a standard | Professional content needs the firm's own review |
| D7 | Billing tiers and prices from your plan | Do not build billing until prices are confirmed; keep limits as settings | |
