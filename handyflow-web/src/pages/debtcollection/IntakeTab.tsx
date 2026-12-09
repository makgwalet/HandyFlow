// src/pages/debtcollection/IntakeTab.tsx
// Customers with overdue invoices and no open case. Review the list and open a case yourself; nothing opens automatically.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { coverNote, daysLabel, filterProblem, leftOutNotes, type Overview } from "./intake.logic"

const fmtR = (n: any) => `R ${Number(n).toLocaleString("en-ZA", { minimumFractionDigits: 2 })}`
const inp: React.CSSProperties = { padding: "7px 10px", border: "1.5px solid var(--hf-border)", borderRadius: 7, fontSize: 13, width: 110 }
const btn: React.CSSProperties = { padding: "6px 12px", border: "1px solid var(--hf-border)", borderRadius: 7, background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer" }

export default function IntakeTab() {
  const qc = useQueryClient()
  const [minDays, setMinDays] = useState("30")
  const [minBalance, setMinBalance] = useState("")
  const [confirming, setConfirming] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [message, setMessage] = useState<string | null>(null)
  const problem = filterProblem(minDays, minBalance)
  const { data, isLoading, isError } = useQuery<Overview>({
    queryKey: ["dc-intake", minDays, minBalance], enabled: !problem,
    queryFn: async () => { const r = await apiClient.get("/api/v1/debtcollection/intake/overdue", { params: { minDaysOverdue: Number(minDays), ...(minBalance.trim() !== "" ? { minBalance: Number(minBalance) } : {}) } }); return r.data?.data ?? r.data },
  })
  const open = useMutation({
    mutationFn: (customerId: string) => apiClient.post("/api/v1/debtcollection/cases/open-for-customer", { customerId }),
    onSuccess: () => { setError(null); setConfirming(null); setMessage("Case opened."); qc.invalidateQueries({ queryKey: ["dc-intake"] }); qc.invalidateQueries({ queryKey: ["dc-cases"] }) },
    onError: (e: any) => { setMessage(null); setError(e?.response?.data?.message ?? "Could not open the case. Please try again.") },
  })
  const rows = data?.rows ?? []
  return (
    <div style={{ maxWidth: 900 }}>
      <h2 style={{ fontSize: 16, fontWeight: 700, margin: "0 0 4px" }}>Overdue invoices without a case</h2>
      <p style={{ fontSize: 13, color: "var(--hf-text-muted)", margin: "0 0 14px" }}>Customers with overdue invoices and no open case, largest first. Nothing opens by itself: choose who to open a case for.</p>
      <div style={{ display: "flex", gap: 12, alignItems: "center", flexWrap: "wrap", marginBottom: 6 }}>
        <label style={{ fontSize: 12.5 }} htmlFor="in-days">Overdue by at least (days)</label>
        <input id="in-days" style={inp} inputMode="numeric" value={minDays} onChange={e => setMinDays(e.target.value)} />
        <label style={{ fontSize: 12.5 }} htmlFor="in-bal">Owing at least (R)</label>
        <input id="in-bal" style={inp} inputMode="decimal" value={minBalance} onChange={e => setMinBalance(e.target.value)} />
      </div>
      {problem && <p style={{ fontSize: 12, color: "var(--hf-danger-text)" }}>{problem}</p>}
      {message && <p role="status" style={{ fontSize: 12.5 }}>{message}</p>}
      {error && <p role="alert" style={{ fontSize: 12.5, color: "var(--hf-danger-text)" }}>{error}</p>}
      {isLoading && !problem && <p style={{ fontSize: 12.5 }}>Loading…</p>}
      {isError && <p role="alert" style={{ fontSize: 12.5, color: "var(--hf-danger-text)" }}>Could not load the list. Please try again.</p>}
      {data && rows.length === 0 && <p style={{ fontSize: 12.5, color: "var(--hf-text-faint)" }}>No customer matches. Every overdue customer already has a case, or none is overdue by that long.</p>}
      {rows.length > 0 && (
        <div style={{ border: "1px solid var(--hf-border)", borderRadius: 12, overflow: "hidden", marginTop: 8 }}>
          {rows.map((r, i) => (
            <div key={r.customerId} style={{ padding: "10px 16px", borderTop: i === 0 ? "none" : "1px solid var(--hf-border-subtle)", fontSize: 12.5 }}>
              <div style={{ display: "flex", justifyContent: "space-between", gap: 12 }}>
                <span><strong>{r.customerName}</strong> · {r.overdueCount} invoice{r.overdueCount === 1 ? "" : "s"} · oldest {daysLabel(r.oldestDaysOverdue)}</span>
                <span style={{ fontWeight: 600 }}>{fmtR(r.overdueOwed)}</span>
              </div>
              <div style={{ marginTop: 6 }}>
                {confirming === r.customerId ? (
                  <span>
                    <span style={{ color: "var(--hf-text-muted)" }}>{coverNote(r, fmtR)} </span>
                    <button style={btn} disabled={open.isPending} onClick={() => open.mutate(r.customerId)}>Confirm: open case</button>{" "}
                    <button style={btn} onClick={() => setConfirming(null)}>Cancel</button>
                  </span>
                ) : <button style={btn} onClick={() => { setConfirming(r.customerId); setMessage(null); setError(null) }}>Open case</button>}
              </div>
            </div>
          ))}
        </div>
      )}
      {data && leftOutNotes(data, rows.length).map(n => <p key={n} style={{ fontSize: 12, color: "var(--hf-text-muted)", margin: "8px 0 0" }}>{n}</p>)}
    </div>
  )
}
