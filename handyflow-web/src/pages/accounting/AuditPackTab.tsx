// src/pages/accounting/AuditPackTab.tsx
//
// The financial audit pack: build a ZIP of schedules for a period, and check an earlier pack against the books today.
// The server needs both accounting read and audit administration rights.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { AlertCircle, CheckCircle } from "lucide-react"
import { apiClient } from "../../api/client"
import { usePermission } from "../../hooks/usePermission"
import { todayLocal } from "./pdfDownload"
import { packFileName, periodProblem, shortHash, verificationText, type PackRun, type PackVerification } from "./auditPack.logic"

const unwrap = <T,>(res: { data?: { data?: unknown } }): T => (res.data?.data ?? res.data) as T
const errorOf = (e: unknown, fallback: string): string => (e as { response?: { data?: { message?: string } } })?.response?.data?.message ?? fallback
const when = (d: string) => new Date(d).toLocaleString("en-ZA", { dateStyle: "medium", timeStyle: "short" })

function saveBlob(blob: Blob, name: string) {
  const link = document.createElement("a")
  link.href = URL.createObjectURL(blob)
  link.download = name
  document.body.appendChild(link)
  link.click()
  link.remove()
  URL.revokeObjectURL(link.href)
}

export default function AuditPackTab() {
  const qc = useQueryClient()
  const allowed = usePermission("AUDIT_ADMIN")
  const [from, setFrom] = useState(`${todayLocal().slice(0, 4)}-01-01`)
  const [to, setTo] = useState(todayLocal())
  const [error, setError] = useState("")
  const [notice, setNotice] = useState("")
  const [verified, setVerified] = useState<Record<string, PackVerification>>({})
  const problem = periodProblem(from, to)

  const { data: runs = [], isLoading } = useQuery<PackRun[]>({
    queryKey: ["audit-pack-runs"],
    enabled: allowed,
    queryFn: async () => { const d = unwrap<PackRun[]>(await apiClient.get("/api/v1/accounting/audit-pack/runs")); return Array.isArray(d) ? d : [] },
  })

  const generate = useMutation({
    mutationFn: async () => {
      const res = await apiClient.post("/api/v1/accounting/audit-pack", { from, to, engagementId: null }, { responseType: "blob" })
      saveBlob(new Blob([res.data], { type: "application/zip" }), packFileName(from, to))
      return String((res.headers as Record<string, unknown> | undefined)?.["x-audit-pack-sha256"] ?? "")
    },
    onSuccess: sha => { setError(""); setNotice(`Pack downloaded${sha ? ` (fingerprint ${shortHash(sha)})` : ""}.`); qc.invalidateQueries({ queryKey: ["audit-pack-runs"] }) },
    onError: (e: unknown) => { setNotice(""); setError(errorOf(e, "The pack could not be created. Check the period and try again.")) },
  })

  const verify = useMutation({
    mutationFn: async (run: PackRun) => ({ id: run.id, v: unwrap<PackVerification>(await apiClient.post(`/api/v1/accounting/audit-pack/runs/${run.id}/verify`)) }),
    onSuccess: r => { setError(""); setVerified(prev => ({ ...prev, [r.id]: r.v })) },
    onError: (e: unknown) => setError(errorOf(e, "The pack could not be checked.")),
  })

  if (!allowed) {
    return <div style={{ padding: 40, textAlign: "center", color: "var(--hf-text-muted)", fontSize: 14 }}>
      The audit pack holds the whole ledger for a period. It needs audit administration rights.
    </div>
  }

  return (
    <div>
      <h2 style={{ margin: 0, fontSize: 18, fontWeight: 700, color: "var(--hf-text)" }}>Audit pack</h2>
      <p style={{ margin: "4px 0 16px", fontSize: 13, color: "var(--hf-text-muted)", maxWidth: 680 }}>
        A ZIP of reproducible schedules for an external audit, with a manifest and a fingerprint. Every pack made is recorded, and
        can be checked later: it says whether the books still produce the same pack.
      </p>

      {error && <div role="alert" style={{ display: "flex", alignItems: "center", gap: 8, padding: "10px 12px", marginBottom: 16, borderRadius: 8, fontSize: 13,
        background: "var(--hf-danger-soft)", border: "1px solid var(--hf-danger-border)", color: "var(--hf-danger-text)" }}><AlertCircle size={14} aria-hidden="true" />{error}</div>}
      {notice && !error && <div role="status" style={{ display: "flex", alignItems: "center", gap: 8, padding: "10px 12px", marginBottom: 16, borderRadius: 8, fontSize: 13,
        background: "var(--hf-success-soft)", border: "1px solid var(--hf-success-border-subtle)", color: "var(--hf-success-text-strong)" }}><CheckCircle size={14} aria-hidden="true" />{notice}</div>}

      <div style={{ display: "flex", gap: 12, alignItems: "flex-end", flexWrap: "wrap", marginBottom: 8 }}>
        <label style={{ fontSize: 12, color: "var(--hf-text-secondary)" }}>From
          <input type="date" aria-label="From" value={from} onChange={e => setFrom(e.target.value)} style={{ display: "block", marginTop: 4, fontSize: 13 }} /></label>
        <label style={{ fontSize: 12, color: "var(--hf-text-secondary)" }}>To
          <input type="date" aria-label="To" value={to} onChange={e => setTo(e.target.value)} style={{ display: "block", marginTop: 4, fontSize: 13 }} /></label>
        <button onClick={() => generate.mutate()} disabled={!!problem || generate.isPending}
          style={{ padding: "8px 16px", borderRadius: 8, border: "none", fontSize: 13, fontWeight: 600, cursor: "pointer",
            background: "var(--hf-primary)", color: "var(--hf-text-on-solid)", opacity: problem ? 0.5 : 1 }}>
          {generate.isPending ? "Building..." : "Build and download"}
        </button>
      </div>
      {problem && <div style={{ fontSize: 12, color: "var(--hf-danger-text)", marginBottom: 12 }}>{problem}</div>}

      <h3 style={{ margin: "20px 0 8px", fontSize: 14, fontWeight: 700, color: "var(--hf-text)" }}>Packs made</h3>
      <div style={{ background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 12, overflow: "hidden" }}>
        {isLoading ? <div style={{ padding: 24, textAlign: "center", color: "var(--hf-text-faint)" }}>Loading...</div>
          : runs.length === 0 ? <div style={{ padding: 24, textAlign: "center", color: "var(--hf-text-muted)", fontSize: 13 }}>No pack has been made yet.</div>
          : <ul style={{ listStyle: "none", margin: 0, padding: 0 }}>
            {runs.map(r => (
              <li key={r.id} style={{ padding: "12px 16px", borderBottom: "1px solid var(--hf-border-subtle)", fontSize: 13 }}>
                <div style={{ display: "flex", justifyContent: "space-between", gap: 12, flexWrap: "wrap" }}>
                  <div>
                    <div style={{ fontWeight: 600, color: "var(--hf-text)" }}>{r.from} to {r.to}</div>
                    <div style={{ fontSize: 12, color: "var(--hf-text-faint)" }}>Made {when(r.generatedAt)} · {r.fileCount} files · fingerprint {shortHash(r.packSha256)}</div>
                  </div>
                  <button onClick={() => verify.mutate(r)} disabled={verify.isPending} aria-label={`Check pack ${r.from} to ${r.to}`}
                    style={{ alignSelf: "center", padding: "6px 12px", borderRadius: 8, fontSize: 12, fontWeight: 600, cursor: "pointer",
                      border: "1px solid var(--hf-border)", background: "var(--hf-surface-sunken)", color: "var(--hf-text)" }}>
                    Check against the books now
                  </button>
                </div>
                {verified[r.id] && (
                  <div role="status" style={{ marginTop: 6, fontSize: 12, color: verified[r.id].matches ? "var(--hf-success-text-strong)" : "var(--hf-warning-text-deep)" }}>
                    {verificationText(verified[r.id])}
                  </div>
                )}
              </li>
            ))}
          </ul>}
      </div>
    </div>
  )
}
