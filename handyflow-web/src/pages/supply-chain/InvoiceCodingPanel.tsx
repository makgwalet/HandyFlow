// SC-4b: code a no-PO invoice to a department, cost centre or project so it counts against budgets before approval.
import { useState } from "react"
import { apiClient } from "../../api/client"
import { codingProblem } from "./scmEdit"

const msg = (e: unknown, f: string) => (e as { response?: { data?: { message?: string } } } | null)?.response?.data?.message || f

export default function InvoiceCodingPanel({ invoiceId, department, costCentre, projectRef, onSaved }: {
  invoiceId: string; department?: string | null; costCentre?: string | null; projectRef?: string | null; onSaved: (inv: unknown) => void
}) {
  const [d, setD] = useState(department ?? ""); const [c, setC] = useState(costCentre ?? ""); const [p, setP] = useState(projectRef ?? "")
  const [err, setErr] = useState(""); const [ok, setOk] = useState(false)
  const save = async () => {
    setErr(""); setOk(false)
    const bad = codingProblem(d, c, p)
    if (bad) { setErr(bad); return }
    try {
      const r = await apiClient.put(`/api/v1/supply-chain/supplier-invoices/${invoiceId}/coding`, { department: d.trim() || null, costCentre: c.trim() || null, projectRef: p.trim() || null })
      setOk(true); onSaved(r.data?.data ?? r.data)
    } catch (e) { setErr(msg(e, "The coding could not be saved.")) }
  }
  return (
    <div style={{ marginBottom: 14, border: "1px solid var(--hf-border)", borderRadius: 9, padding: "10px 14px" }}>
      <div style={{ fontSize: 12, fontWeight: 700, marginBottom: 6 }}>Charge this invoice to</div>
      <div style={{ display: "flex", gap: 6, flexWrap: "wrap" }}>
        <input aria-label="Department" placeholder="Department" value={d} onChange={(e) => setD(e.target.value)} />
        <input aria-label="Cost centre" placeholder="Cost centre" value={c} onChange={(e) => setC(e.target.value)} />
        <input aria-label="Project" placeholder="Project" value={p} onChange={(e) => setP(e.target.value)} />
        <button type="button" onClick={() => void save()}>Save coding</button>
      </div>
      {err && <div role="alert" style={{ color: "var(--hf-danger, #b00020)", fontSize: 12, marginTop: 4 }}>{err}</div>}
      {ok && <div role="status" style={{ fontSize: 12, marginTop: 4 }}>Coding saved.</div>}
    </div>
  )
}
