// src/pages/accountant/GroupsTab.tsx
// Client groups: a family, a holding structure or a person with their company and trust, kept together.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermission } from "../../hooks/usePermission"
import { fmtR } from "./practice.logic"

const unwrap = (r: any) => r.data?.data ?? r.data
const unwrapList = (r: any) => { const p = unwrap(r); return Array.isArray(p) ? p : p?.content ?? [] }
const card: React.CSSProperties = { background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 12, padding: 16, marginBottom: 14 }
const inp: React.CSSProperties = { padding: "6px 8px", border: "1.5px solid var(--hf-border)", borderRadius: 8, fontSize: 13, background: "var(--hf-surface)", color: "var(--hf-text)" }
const btn: React.CSSProperties = { padding: "5px 12px", border: "1px solid var(--hf-border)", borderRadius: 8, background: "var(--hf-surface)", cursor: "pointer", fontSize: 12 }
const link: React.CSSProperties = { background: "none", border: "none", padding: 0, color: "var(--hf-primary, #2563eb)", cursor: "pointer", font: "inherit" }

export default function GroupsTab({ onNavigate }: { onNavigate?: (tab: string, clientId?: string) => void }) {
  const qc = useQueryClient()
  const canWrite = usePermission("ACCOUNTANT_CLIENT_WRITE") || usePermission("ACCOUNTANT_WRITE")
  const [name, setName] = useState("")
  const [notes, setNotes] = useState("")
  const [error, setError] = useState("")
  const [addTo, setAddTo] = useState<Record<string, string>>({})
  const canFinance = usePermission("ACCOUNTANT_FINANCE_READ") || usePermission("ACCOUNTANT_READ")
  const [stmtFor, setStmtFor] = useState<string | null>(null)
  const { data: stmt, isLoading: stmtLoading } = useQuery<any>({
    queryKey: ["acc-group-statement", stmtFor], enabled: !!stmtFor && canFinance,
    queryFn: async () => unwrap(await apiClient.get(`/api/v1/accountant/client-groups/${stmtFor}/statement`)),
  })

  const { data: groups = [], isLoading } = useQuery<any[]>({ queryKey: ["acc-groups"], queryFn: async () => unwrap(await apiClient.get("/api/v1/accountant/client-groups")) ?? [] })
  const { data: clients = [] } = useQuery<any[]>({ queryKey: ["acc-clients"], queryFn: async () => unwrapList(await apiClient.get("/api/v1/accountant/clients?size=200")) })
  const inGroup = new Set(groups.flatMap((g: any) => g.members.map((m: any) => m.clientId)))
  const free = clients.filter((c: any) => !inGroup.has(c.id))

  const fail = (e: any) => setError(e?.response?.data?.message ?? "That did not work. Try again.")
  const refresh = () => { setError(""); qc.invalidateQueries({ queryKey: ["acc-groups"] }) }
  const create = useMutation({
    mutationFn: () => apiClient.post("/api/v1/accountant/client-groups", { name, notes }),
    onSuccess: () => { setName(""); setNotes(""); refresh() }, onError: fail,
  })
  const remove = useMutation({ mutationFn: (id: string) => apiClient.delete(`/api/v1/accountant/client-groups/${id}`), onSuccess: refresh, onError: fail })
  const assign = useMutation({
    mutationFn: ({ clientId, groupId }: { clientId: string; groupId: string | null }) => apiClient.put(`/api/v1/accountant/clients/${clientId}/group`, { groupId }),
    onSuccess: refresh, onError: fail,
  })

  return (
    <div>
      <h2 style={{ marginTop: 0 }}>Client groups</h2>
      <p style={{ fontSize: 12, color: "var(--hf-text-secondary)", marginTop: -4 }}>
        Keep related clients together: a family, a holding structure, or a person with their company and trust. A client is in one group at most. You only see clients you are allowed to see.
      </p>
      {error && <div role="alert" style={{ marginBottom: 10, fontSize: 13, color: "var(--hf-danger-text)" }}>{error}</div>}

      {canWrite && (
        <div style={{ ...card, display: "flex", gap: 8, flexWrap: "wrap", alignItems: "center" }}>
          <input aria-label="Group name" placeholder="Group name, e.g. Dlamini family" value={name} maxLength={120} onChange={e => setName(e.target.value)} style={{ ...inp, minWidth: 240 }} />
          <input aria-label="Notes" placeholder="Notes (optional)" value={notes} maxLength={500} onChange={e => setNotes(e.target.value)} style={{ ...inp, flex: 1, minWidth: 200 }} />
          <button style={btn} disabled={!name.trim() || create.isPending} onClick={() => create.mutate()}>Create group</button>
        </div>
      )}

      {isLoading ? <div>Loading…</div> : groups.length === 0 ? (
        <div style={{ color: "var(--hf-text-secondary)", fontSize: 13 }}>No groups yet.</div>
      ) : groups.map((g: any) => (
        <div key={g.id} style={card}>
          <div style={{ display: "flex", justifyContent: "space-between", alignItems: "baseline", gap: 8, flexWrap: "wrap" }}>
            <h3 style={{ margin: 0 }}>{g.name} <span style={{ fontWeight: 400, color: "var(--hf-text-secondary)", fontSize: 13 }}>({g.memberCount} client{g.memberCount === 1 ? "" : "s"})</span></h3>
            <div style={{ fontSize: 12, color: "var(--hf-text-secondary)" }}>
              {g.ficaIncomplete > 0 && <span style={{ marginRight: 12 }}>{g.ficaIncomplete} with FICA not complete</span>}
              {g.overdueDeadlines > 0 && <span style={{ color: "var(--hf-danger-text, #b91c1c)", fontWeight: 600 }}>{g.overdueDeadlines} overdue deadline{g.overdueDeadlines === 1 ? "" : "s"}</span>}
            </div>
          </div>
          {g.notes && <div style={{ fontSize: 12, color: "var(--hf-text-secondary)", margin: "4px 0" }}>{g.notes}</div>}
          {canFinance && <div style={{ margin: "6px 0" }}>
            <button style={btn} onClick={() => setStmtFor(stmtFor === g.id ? null : g.id)}>{stmtFor === g.id ? "Hide statement" : "Group statement"}</button>
          </div>}
          {stmtFor === g.id && (stmtLoading || !stmt ? <div>Loading…</div> : (
            <div className="hf-print-area" style={{ border: "1px solid var(--hf-border)", borderRadius: 8, padding: 12, margin: "6px 0", fontSize: 12 }}>
              <div style={{ display: "flex", justifyContent: "space-between", alignItems: "baseline" }}>
                <b>Statement for {stmt.groupName}, as at {stmt.asOf}</b>
                <button style={btn} onClick={() => window.print()}>Print</button>
              </div>
              {stmt.someClientsHidden && <div style={{ color: "var(--hf-text-secondary)", margin: "4px 0" }}>Some members are not shown because you do not have access to them, so this is not the group's full balance.</div>}
              <table style={{ width: "100%", borderCollapse: "collapse", marginTop: 6 }}>
                <thead><tr><th style={{ textAlign: "left" }}>Invoice</th><th style={{ textAlign: "left" }}>Due</th><th style={{ textAlign: "right" }}>Total</th><th style={{ textAlign: "right" }}>Paid</th><th style={{ textAlign: "right" }}>Balance</th><th style={{ textAlign: "right" }}>Days overdue</th></tr></thead>
                {stmt.members.map((m: any) => (
                  <tbody key={m.clientId}>
                    <tr><td colSpan={6} style={{ paddingTop: 8, fontWeight: 700 }}>{m.clientName}</td></tr>
                    {m.lines.length === 0 && <tr><td colSpan={6} style={{ color: "var(--hf-text-secondary)" }}>Nothing owing.</td></tr>}
                    {m.lines.map((l: any) => (
                      <tr key={l.feeNoteId}><td>{l.invoiceNumber}</td><td>{l.dueDate}</td><td style={{ textAlign: "right" }}>{fmtR(l.total)}</td><td style={{ textAlign: "right" }}>{fmtR(l.paid)}</td><td style={{ textAlign: "right" }}>{fmtR(l.balance)}</td><td style={{ textAlign: "right" }}>{l.daysOverdue || "—"}</td></tr>))}
                    {m.lines.length > 0 && <tr><td colSpan={4} style={{ textAlign: "right" }}>Subtotal</td><td style={{ textAlign: "right", fontWeight: 600 }}>{fmtR(m.balance)}</td><td /></tr>}
                  </tbody>))}
              </table>
              <div style={{ marginTop: 8, display: "flex", gap: 14, flexWrap: "wrap" }}>
                <span>Current {fmtR(stmt.current)}</span><span>1–30 {fmtR(stmt.d1to30)}</span><span>31–60 {fmtR(stmt.d31to60)}</span><span>61–90 {fmtR(stmt.d61to90)}</span><span>Over 90 {fmtR(stmt.over90)}</span>
                <b style={{ marginLeft: "auto" }}>Total owing {fmtR(stmt.totalBalance)}</b>
              </div>
              <div style={{ marginTop: 6, color: "var(--hf-text-secondary)" }}>This is a view of what is owed today. Each fee note stays with its own client; no new invoice is created. Amounts are as recorded, VAT included where the fee note has it.</div>
            </div>))}
          <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 13, marginTop: 6 }}>
            <tbody>{g.members.map((m: any) => (
              <tr key={m.clientId}>
                <td style={{ padding: "5px 6px", borderTop: "1px solid var(--hf-border)" }}><button style={link} onClick={() => onNavigate?.("clients", m.clientId)}>{m.name}</button></td>
                <td style={{ padding: "5px 6px", borderTop: "1px solid var(--hf-border)" }}>{m.ficaCompleted ? "FICA complete" : "FICA not complete"}</td>
                <td style={{ padding: "5px 6px", borderTop: "1px solid var(--hf-border)" }}>{m.overdueDeadlines > 0 ? `${m.overdueDeadlines} overdue` : "No overdue deadlines"}</td>
                <td style={{ padding: "5px 6px", borderTop: "1px solid var(--hf-border)", textAlign: "right" }}>
                  {canWrite && <button style={btn} onClick={() => assign.mutate({ clientId: m.clientId, groupId: null })}>Remove</button>}
                </td>
              </tr>))}</tbody>
          </table>
          {canWrite && (
            <div style={{ display: "flex", gap: 8, marginTop: 8, flexWrap: "wrap" }}>
              <select aria-label={`Add a client to ${g.name}`} value={addTo[g.id] ?? ""} onChange={e => setAddTo({ ...addTo, [g.id]: e.target.value })} style={{ ...inp, minWidth: 240 }}>
                <option value="">Add a client…</option>
                {free.map((c: any) => <option key={c.id} value={c.id}>{c.tradingName}</option>)}
              </select>
              <button style={btn} disabled={!addTo[g.id]} onClick={() => { assign.mutate({ clientId: addTo[g.id], groupId: g.id }); setAddTo({ ...addTo, [g.id]: "" }) }}>Add</button>
              <button style={{ ...btn, marginLeft: "auto" }} disabled={remove.isPending} onClick={() => remove.mutate(g.id)}>Delete group</button>
            </div>
          )}
        </div>
      ))}
    </div>
  )
}
