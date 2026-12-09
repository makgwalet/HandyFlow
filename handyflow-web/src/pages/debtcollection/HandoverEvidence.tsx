// For one handover: pick which of the case's own documents go with it (while it is a draft), and read the frozen package once it is built.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { evidenceHint, missingFromCase, prettyPackage, sameSelection, sizeText, toggleId, type CaseEvidence } from "./handoverEvidence.logic"

const BASE = "/api/v1/debtcollection"
const btn: React.CSSProperties = { padding: "6px 12px", border: "1px solid var(--hf-border)", borderRadius: 7, background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer" }

export default function HandoverEvidence({ caseId, handover, canManage, onChanged }: { caseId: string; handover: any; canManage: boolean; onChanged?: () => void }) {
  const qc = useQueryClient()
  const isDraft = handover.status === "DRAFT"
  const saved: string[] = Array.isArray(handover.evidenceIds) ? handover.evidenceIds : []
  const [open, setOpen] = useState(false)
  const [picked, setPicked] = useState<string[] | null>(null)
  const [pkg, setPkg] = useState<{ text: string; hash: string } | null>(null)
  const [error, setError] = useState<string | null>(null)
  const selected = picked ?? saved

  const evidence = useQuery<CaseEvidence[]>({ queryKey: ["dc-case-evidence", caseId], queryFn: async () => { const r: any = await apiClient.get(`${BASE}/cases/${caseId}/evidence`); return r.data?.data ?? r.data ?? [] }, enabled: open })
  const fail = (e: any) => setError(e?.response?.data?.message ?? "Something went wrong. Please try again.")
  const save = useMutation({
    mutationFn: () => apiClient.put(`${BASE}/legal-handovers/${handover.id}`, { agreementType: handover.agreementType, creditorAuthorityNote: handover.creditorAuthorityNote ?? null, notes: handover.notes ?? null, evidenceIds: effective }),
    onSuccess: () => { setError(null); setPicked(null); setOpen(false); qc.invalidateQueries({ queryKey: ["dc-handovers", caseId] }); onChanged?.() }, onError: fail,
  })
  const loadPackage = useMutation({
    mutationFn: async () => { const r: any = await apiClient.get(`${BASE}/legal-handovers/${handover.id}/package`); return { text: prettyPackage(r.data), hash: r.headers?.["x-package-sha256"] ?? handover.packageHash ?? "" } },
    onSuccess: p => { setError(null); setPkg(p) }, onError: fail,
  })

  const list = evidence.data ?? []
  const gone = evidence.data ? missingFromCase(selected, list) : []
  const effective = selected.filter(id => !gone.includes(id))

  return (
    <div style={{ marginTop: 8 }}>
      <div style={{ color: "var(--hf-text-muted)" }}>Evidence attached: {saved.length}</div>
      {error && <div role="alert" style={{ color: "var(--hf-danger-text)", marginTop: 4 }}>{error}</div>}
      <div style={{ display: "flex", gap: 8, marginTop: 6, flexWrap: "wrap" }}>
        {isDraft && canManage && <button style={btn} onClick={() => setOpen(o => !o)}>{open ? "Close evidence list" : "Choose evidence"}</button>}
        {handover.packageVersion > 0 && canManage && <button style={btn} disabled={loadPackage.isPending} onClick={() => (pkg ? setPkg(null) : loadPackage.mutate())}>{pkg ? "Hide package" : "View package"}</button>}
      </div>

      {open && (
        <div style={{ marginTop: 6 }}>
          <div style={{ fontSize: 11, color: "var(--hf-text-muted)", marginBottom: 4 }}>{evidence.isLoading ? "Loading..." : evidenceHint(list.length)}</div>
          {list.map(e => (
            <label key={e.id} style={{ display: "flex", gap: 8, alignItems: "center", padding: "3px 0" }}>
              <input type="checkbox" checked={selected.includes(e.id)} onChange={() => setPicked(toggleId(selected, e.id))} aria-label={e.fileName} />
              <span style={{ flex: 1 }}>{e.fileName} <span style={{ color: "var(--hf-text-muted)" }}>· {e.evidenceType}{e.fileSizeBytes != null ? ` · ${sizeText(e.fileSizeBytes)}` : ""}</span></span>
            </label>
          ))}
          {gone.length > 0 && <div style={{ fontSize: 11, color: "var(--hf-danger-text)" }}>{gone.length} chosen item{gone.length === 1 ? " is" : "s are"} no longer on this case and will be left out when you save.</div>}
          <button style={{ ...btn, marginTop: 6 }} disabled={sameSelection(effective, saved) || save.isPending} onClick={() => save.mutate()}>Save evidence choice</button>
        </div>
      )}

      {pkg && (
        <div style={{ marginTop: 8 }}>
          <div style={{ fontSize: 11, color: "var(--hf-text-muted)", marginBottom: 4 }}>This is exactly what Legal Practice receives, version {handover.packageVersion}. It contains personal information.{pkg.hash ? ` Checksum (SHA-256): ${pkg.hash}` : ""}</div>
          <pre aria-label="Handover package" style={{ maxHeight: 320, overflow: "auto", background: "var(--hf-surface-sunken)", border: "1px solid var(--hf-border)", borderRadius: 7, padding: 8, fontSize: 11, margin: 0 }}>{pkg.text}</pre>
        </div>
      )}
    </div>
  )
}
