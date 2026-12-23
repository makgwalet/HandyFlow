// Notes to employees on one pay run. Payroll staff write the words themselves (optionally starting from one of the internal points, which they can edit);
// the employee sees a note on My pay once the run is issued. A note can be withdrawn; its words stay on record.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { cleanNotes, noteProblem, runNotesUrl, withdrawNoteUrl, NOTE_MAX, type RunNote } from "./payslipNoteText.logic"

interface Slip { employeeId: string; employeeName: string }

export default function PayslipNotesPanel({ runId, status, slips, points, canWrite }: { runId: string; status: string; slips: Slip[]; points: Map<string, string[]> | undefined; canWrite: boolean }) {
  const qc = useQueryClient()
  const [employeeId, setEmployeeId] = useState(""), [text, setText] = useState(""), [error, setError] = useState("")
  const key = ["hr-run-notes", runId]
  const notes = useQuery<RunNote[]>({
    queryKey: key, retry: false,
    queryFn: async () => { const r: any = await apiClient.get(runNotesUrl(runId)); return cleanNotes<RunNote>(r?.data?.data ?? r?.data) },
  })
  const name = (id: string) => slips.find(s => s.employeeId === id)?.employeeName ?? "Employee"
  const problem = !employeeId ? "Choose the employee." : noteProblem(text)
  const add = useMutation({
    mutationFn: () => apiClient.post(runNotesUrl(runId), { employeeId, note: text.trim() }),
    onSuccess: () => { setText(""); setError(""); qc.invalidateQueries({ queryKey: key }) },
    onError: (e: any) => setError(e?.response?.data?.message ?? "The note could not be saved."),
  })
  const withdraw = useMutation({
    mutationFn: (id: string) => apiClient.post(withdrawNoteUrl(id)),
    onSuccess: () => qc.invalidateQueries({ queryKey: key }),
    onError: (e: any) => setError(e?.response?.data?.message ?? "The note could not be withdrawn."),
  })
  if (status === "CANCELLED") return null
  const list = notes.data ?? []
  if (!canWrite && list.length === 0) return null
  const issued = status === "FINALISED" || status === "COMPLETED"
  return (
    <details style={{ margin: "0 0 12px", fontSize: 13 }}>
      <summary style={{ cursor: "pointer", fontWeight: 600 }}>Notes to employees{list.length ? ` (${list.length})` : ""}</summary>
      <div style={{ padding: "8px 0", color: "var(--hf-text-muted)", fontSize: 12 }}>
        {issued ? "Employees see these on My pay now." : "Employees see these on My pay once the run is issued."} The internal points are never shown to employees; write only what you want them to read.
      </div>
      {notes.isError && <div role="alert" style={{ color: "var(--hf-danger-text)" }}>The notes could not be loaded.</div>}
      <ul aria-label="Notes to employees" style={{ margin: 0, paddingLeft: 16 }}>
        {list.map(n => (
          <li key={n.id} style={{ marginBottom: 4, opacity: n.withdrawnAt ? 0.6 : 1 }}>
            <b>{name(n.employeeId)}:</b> {n.note}{n.withdrawnAt ? " (withdrawn)" : ""}
            {canWrite && !n.withdrawnAt && <button onClick={() => withdraw.mutate(n.id)} style={{ marginLeft: 8, fontSize: 11 }}>Withdraw</button>}
          </li>))}
      </ul>
      {canWrite && (
        <div style={{ marginTop: 8, display: "grid", gap: 6, maxWidth: 520 }}>
          <label>Employee
            <select aria-label="Employee" value={employeeId} onChange={e => { setEmployeeId(e.target.value); setText("") }} style={{ display: "block", width: "100%" }}>
              <option value="">Choose…</option>
              {slips.map(s => <option key={s.employeeId} value={s.employeeId}>{s.employeeName}</option>)}
            </select>
          </label>
          {employeeId && (points?.get(employeeId) ?? []).length > 0 && (
            <label>Start from a point (you can edit it)
              <select aria-label="Start from a point" value="" onChange={e => { if (e.target.value) setText(e.target.value.slice(0, NOTE_MAX)) }} style={{ display: "block", width: "100%" }}>
                <option value="">None</option>
                {(points?.get(employeeId) ?? []).map((p, i) => <option key={i} value={p}>{p.slice(0, 80)}</option>)}
              </select>
            </label>)}
          <label>Note for the employee
            <textarea aria-label="Note for the employee" value={text} maxLength={NOTE_MAX + 50} onChange={e => setText(e.target.value)} rows={3} style={{ display: "block", width: "100%" }} />
          </label>
          {text !== "" && problem && <div style={{ color: "var(--hf-text-muted)" }}>{problem}</div>}
          {error && <div role="alert" style={{ color: "var(--hf-danger-text)" }}>{error}</div>}
          <div><button disabled={!!problem || add.isPending} onClick={() => { setError(""); add.mutate() }}>{add.isPending ? "Saving…" : "Save note"}</button></div>
        </div>)}
    </details>)
}
