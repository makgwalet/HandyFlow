// src/pages/accountant/ClientDocumentChecklistPanel.tsx
// The documents a practice usually needs from this client for a year, and which have arrived. Matching is by file name
// and request wording only: nothing reads inside a document. The list is a starting point; adjust what you ask for.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermission } from "../../hooks/usePermission"
import { checklistSummary, CHECKLIST_STATUS_LABEL, dueDateProblem } from "./documentChecklist.logic"

const unwrap = (r: any) => r.data?.data ?? r.data
const inp: React.CSSProperties = { padding: "6px 8px", border: "1.5px solid var(--hf-border)", borderRadius: 8, fontSize: 12, background: "var(--hf-surface)", color: "var(--hf-text)" }
const btn: React.CSSProperties = { padding: "5px 10px", border: "1px solid var(--hf-border)", borderRadius: 8, background: "var(--hf-surface)", cursor: "pointer", fontSize: 12 }
const COLOUR: Record<string, string> = { RECEIVED: "#15803d", REQUESTED: "#b45309", MISSING: "#b91c1c" }

export default function ClientDocumentChecklistPanel({ clientId }: { clientId: string }) {
  const qc = useQueryClient()
  const canWrite = usePermission("ACCOUNTANT_CLIENT_WRITE") || usePermission("ACCOUNTANT_WRITE")
  const [year, setYear] = useState<number | null>(null)
  const [due, setDue] = useState("")
  const [error, setError] = useState("")
  const [done, setDone] = useState(false)
  const base = `/api/v1/accountant/clients/${clientId}/document-checklist`
  const { data: c } = useQuery<any>({ queryKey: ["acc-doc-checklist", clientId, year], queryFn: async () => unwrap(await apiClient.get(base, { params: year ? { year } : {} })) })
  const request = useMutation({
    mutationFn: () => apiClient.post(`${base}/request`, { year: c.year, dueDate: due || null }),
    onSuccess: () => { setError(""); setDone(true); setDue(""); for (const k of ["acc-doc-checklist", "acc-doc-requests"]) qc.invalidateQueries({ queryKey: [k] }) },
    onError: (e: any) => setError(e?.response?.data?.message ?? "That did not work. Try again."),
  })
  if (!c) return null
  const today = new Date().toISOString().slice(0, 10)
  const dueProblem = dueDateProblem(due, today)

  return (
    <div style={{ marginTop: 16 }}>
      <h4 style={{ margin: "0 0 2px" }}>Document checklist</h4>
      <div style={{ fontSize: 12, color: "var(--hf-text-secondary)", marginBottom: 6 }}>
        <label>Financial year <select style={inp} value={c.year} onChange={e => { setYear(Number(e.target.value)); setDone(false) }}>
          {[c.year + 1, c.year, c.year - 1, c.year - 2].map(y => <option key={y} value={y}>{y}</option>)}
        </select></label>{" "}
        {checklistSummary(c)}
      </div>
      <ul style={{ listStyle: "none", margin: 0, padding: 0, fontSize: 12 }}>
        {c.items.map((r: any) => (
          <li key={r.key} style={{ padding: "3px 0", borderTop: "1px solid var(--hf-border)" }}>
            <span style={{ color: COLOUR[r.status], fontWeight: 600, display: "inline-block", width: 74 }}>{CHECKLIST_STATUS_LABEL[r.status]}</span>
            {r.label}{r.evidence && <span style={{ color: "var(--hf-text-secondary)" }}> ({r.evidence})</span>}
          </li>
        ))}
      </ul>
      <div style={{ fontSize: 11, color: "var(--hf-text-secondary)", marginTop: 4 }}>A starting list only. Matching looks at file names and request wording, not what is inside the documents.</div>
      {canWrite && c.missing > 0 && (
        <div style={{ marginTop: 8, display: "flex", gap: 6, alignItems: "center", flexWrap: "wrap" }}>
          <input style={inp} type="date" aria-label="Due date" value={due} onChange={e => setDue(e.target.value)} />
          <button style={btn} disabled={!!dueProblem || request.isPending} onClick={() => request.mutate()}>Ask the client for the {c.missing} missing</button>
          {dueProblem && <span style={{ fontSize: 12 }}>{dueProblem}</span>}
        </div>
      )}
      {done && <div style={{ fontSize: 12, marginTop: 4 }}>Request sent to the client.</div>}
      {error && <div role="alert" style={{ fontSize: 12, color: "#b91c1c", marginTop: 4 }}>{error}</div>}
    </div>
  )
}
