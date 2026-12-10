import os
import subprocess,collections
def rows(m): return [l.split('|') for l in subprocess.check_output(['python3',os.path.join(os.path.dirname(os.path.abspath(__file__)),'endpoints.py'),m],text=True).splitlines()]
out=["# 13 — API reference (generated from the controllers)","",
"Generated on 2026-12-10 from the `@RequestMapping`, `@GetMapping` and similar annotations and the `@PreAuthorize` rules in `api/` of both modules. Paths start with `/api/v1`. Authorities: `AP_READ`, `AP_MANAGE`, `AP_ADMIN` are `AUDITPRACTICE_READ`, `_MANAGE`, `_ADMIN`. `PORTAL_USER` is the external auditor's portal login. PUBLIC means no login: the confirmation answer page (a one-time token) and the auditor portal register and login.","",
"How to read the Authority column: any one of the listed authorities is enough. Every firm-side method also calls `featureGuard.requireModule(\"auditpractice\")` (the business must have the module) and reads the tenant from the login, never from the request. If this file and the code disagree, the code wins: re-run the generator (see 23-DEVELOPER-GUIDE).","",
"The router in the front end is `/auditor-practice/:section?` (firm) and `/external-audit/:section?` (business). The auditor's own portal is `/auditor/portal`.",""]
for title,m in (("Part A — Auditor Practice (the audit firm)","auditpractice"),("Part B — External Audit (the audited business) and the auditor portal","auditor")):
    R=rows(m); out+=[f"## {title}","",f"{len(R)} routes.",""]
    g=collections.OrderedDict()
    for c,v,p,a,fn in R: g.setdefault(c,[]).append((v,p,a,fn))
    for c,L in g.items():
        out+=[f"### {c.replace('Controller','')}","","| Method | Path | Authority | Handler |","|---|---|---|---|"]
        for v,p,a,fn in L: out.append(f"| {v} | `{p}` | {a} | {fn} |")
        out.append("")
open(os.path.join(os.path.dirname(os.path.abspath(__file__)),'..','13-API-REFERENCE.md'),'w').write('\n'.join(out))
print(len(out))
