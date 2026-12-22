// "Journal accounts by cost centre": each cost centre can have its own salaries and employer cost accounts in the payroll journal.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { CENTRE_NOTE, canSetCentreAccounts, centreAccountsBody, centreAccountsProblem, type CentreView } from "./journalCentres.logic"

const unwrap = <T,>(r: any): T => r.data?.data ?? r.data
const field = { padding: "7px 9px", border: "1.5px solid var(--hf-border)", borderRadius: 8, fontSize: 13, background: "var(--hf-surface)", color: "var(--hf-text)" }
const errText = (e: any, fallback: string) => (typeof e?.response?.data?.message === "string" && e.response.data.message) || fallback

export default function JournalCentresPanel({ permissions }: { permissions: string[] }) {
  const qc = useQueryClient()
  const mayEdit = canSetCentreAccounts(permissions)
  const q = useQuery<CentreView | undefined>({ queryKey: ["hr-journal-centres"], retry: false, queryFn: async () => unwrap<CentreView>(await apiClient.get("/api/v1/hr/accounting/cost-centres")) })
  const [id, setId] = useState(""), [sal, setSal] = useState(""), [emp, setEmp] = useState(""), [why, setWhy] = useState("")
  const [error, setError] = useState(""), [saved, setSaved] = useState("")
  const save = useMutation({
    mutationFn: async () => apiClient.put(`/api/v1/hr/accounting/cost-centres/${id}`, centreAccountsBody(sal, emp, why)),
    onSuccess: () => { setWhy(""); setError(""); setSaved("Saved. It applies to pay runs posted from now on."); qc.invalidateQueries({ queryKey: ["hr-journal-centres"] }) },
    onError: e => { setSaved(""); setError(errText(e, "The accounts could not be saved.")) },
  })
  const v = q.data
  if (q.isError || !v || !Array.isArray(v.centres) || v.centres.length === 0) return null // no cost centres, or no right to see them: show nothing
  const problem = !id ? "Choose the cost centre." : centreAccountsProblem(sal, emp, why)
  const pick = (cid: string) => { const c = v.centres.find(x => x.costCentreId === cid); setSaved(""); setId(cid); setSal(c?.salaries ?? ""); setEmp(c?.employerCost ?? "") }

  return (
    <section aria-label="Journal accounts by cost centre" style={{ border: "1px solid var(--hf-border)", borderRadius: 10, padding: 16, marginBottom: 18, background: "var(--hf-surface)" }}>
      <div style={{ fontWeight: 700, fontSize: 14 }}>Journal accounts by cost centre</div>
      <div style={{ fontSize: 12, color: "var(--hf-text-muted)", margin: "3px 0 10px" }}>{CENTRE_NOTE}</div>
      <table style={{ width: "100%", fontSize: 13, borderCollapse: "collapse" }}>
        <thead><tr style={{ textAlign: "left", color: "var(--hf-text-muted)" }}><th style={{ padding: "4px 0" }}>Cost centre</th><th>Salaries account</th><th>Employer cost account</th></tr></thead>
        <tbody>{v.centres.map(c => <tr key={c.costCentreId} style={{ borderTop: "1px solid var(--hf-border-subtle)" }}>
          <td style={{ padding: "5px 0" }}>{c.code} · {c.name}</td><td>{c.salaries ?? "Company account"}</td><td>{c.employerCost ?? "Company account"}</td></tr>)}</tbody>
      </table>
      {mayEdit ? (
        <div style={{ display: "flex", gap: 10, flexWrap: "wrap", alignItems: "flex-end", marginTop: 10 }}>
          <div><label htmlFor="jc-centre" style={{ display: "block", fontSize: 12, marginBottom: 3 }}>Cost centre</label>
            <select id="jc-centre" value={id} style={field} onChange={e => pick(e.target.value)}><option value="">Choose…</option>{v.centres.map(c => <option key={c.costCentreId} value={c.costCentreId}>{c.code} · {c.name}</option>)}</select></div>
          <div><label htmlFor="jc-sal" style={{ display: "block", fontSize: 12, marginBottom: 3 }}>Salaries account</label><input id="jc-sal" value={sal} style={{ ...field, width: 110 }} onChange={e => { setSaved(""); setSal(e.target.value) }} /></div>
          <div><label htmlFor="jc-emp" style={{ display: "block", fontSize: 12, marginBottom: 3 }}>Employer cost account</label><input id="jc-emp" value={emp} style={{ ...field, width: 110 }} onChange={e => { setSaved(""); setEmp(e.target.value) }} /></div>
          <div style={{ flex: "1 1 200px" }}><label htmlFor="jc-why" style={{ display: "block", fontSize: 12, marginBottom: 3 }}>Reason</label>
            <input id="jc-why" value={why} style={{ ...field, width: "100%", boxSizing: "border-box" }} onChange={e => { setSaved(""); setWhy(e.target.value) }} /></div>
          <button type="button" aria-label="Save journal accounts" disabled={!!problem || save.isPending} onClick={() => save.mutate()}
            style={{ padding: "8px 14px", border: "none", borderRadius: 8, fontSize: 13, fontWeight: 600, color: "var(--hf-text-on-solid)", cursor: "pointer", background: problem ? "var(--hf-text-faint)" : "var(--hf-primary)" }}>Save</button>
        </div>
      ) : <div style={{ fontSize: 12, color: "var(--hf-text-muted)", paddingTop: 8 }}>Only someone who configures payroll can change these.</div>}
      {error && <div role="alert" style={{ marginTop: 6, fontSize: 12, color: "var(--hf-danger-text)" }}>{error}</div>}
      {saved && <div style={{ marginTop: 6, fontSize: 12, color: "var(--hf-success-text-strong)" }}>{saved}</div>}
    </section>
  )
}
