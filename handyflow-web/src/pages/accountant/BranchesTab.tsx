// src/pages/accountant/BranchesTab.tsx
// Branches (offices). They organise clients and show how each office is doing; they do not limit who can see a client.
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermission } from "../../hooks/usePermission"
import { branchLabel } from "./branches.logic"

const unwrap = (r: any) => r.data?.data ?? r.data
const unwrapList = (r: any) => { const p = unwrap(r); return Array.isArray(p) ? p : p?.content ?? [] }
const card: React.CSSProperties = { background: "var(--hf-surface)", border: "1px solid var(--hf-border)", borderRadius: 12, padding: 16, marginBottom: 14 }
const inp: React.CSSProperties = { padding: "6px 8px", border: "1.5px solid var(--hf-border)", borderRadius: 8, fontSize: 13, background: "var(--hf-surface)", color: "var(--hf-text)" }
const btn: React.CSSProperties = { padding: "5px 12px", border: "1px solid var(--hf-border)", borderRadius: 8, background: "var(--hf-surface)", cursor: "pointer", fontSize: 12 }
const link: React.CSSProperties = { background: "none", border: "none", padding: 0, color: "var(--hf-primary, #2563eb)", cursor: "pointer", font: "inherit" }

export default function BranchesTab({ onNavigate }: { onNavigate?: (tab: string, clientId?: string) => void }) {
  const qc = useQueryClient()
  const canManage = usePermission("ACCOUNTANT_PRACTICE_MANAGE") || usePermission("ACCOUNTANT_WRITE")
  const canAssign = usePermission("ACCOUNTANT_CLIENT_WRITE") || usePermission("ACCOUNTANT_WRITE")
  const [form, setForm] = useState({ name: "", code: "", city: "" })
  const [error, setError] = useState("")
  const [addTo, setAddTo] = useState<Record<string, string>>({})

  const { data, isLoading } = useQuery<any>({ queryKey: ["acc-branches"], queryFn: async () => unwrap(await apiClient.get("/api/v1/accountant/branches")) })
  const { data: clients = [] } = useQuery<any[]>({ queryKey: ["acc-clients"], queryFn: async () => unwrapList(await apiClient.get("/api/v1/accountant/clients?size=200")) })
  const branches: any[] = data?.branches ?? []
  const placed = new Set(branches.flatMap((b: any) => b.members.map((m: any) => m.clientId)))
  const free = clients.filter((c: any) => !placed.has(c.id))

  const fail = (e: any) => setError(e?.response?.data?.message ?? "That did not work. Try again.")
  const refresh = () => { setError(""); qc.invalidateQueries({ queryKey: ["acc-branches"] }) }
  const create = useMutation({ mutationFn: () => apiClient.post("/api/v1/accountant/branches", form), onSuccess: () => { setForm({ name: "", code: "", city: "" }); refresh() }, onError: fail })
  const toggle = useMutation({ mutationFn: (b: any) => apiClient.put(`/api/v1/accountant/branches/${b.id}`, { name: b.name, code: b.code, city: b.city, active: !b.active }), onSuccess: refresh, onError: fail })
  const remove = useMutation({ mutationFn: (id: string) => apiClient.delete(`/api/v1/accountant/branches/${id}`), onSuccess: refresh, onError: fail })
  const assign = useMutation({
    mutationFn: ({ clientId, branchId }: { clientId: string; branchId: string | null }) => apiClient.put(`/api/v1/accountant/clients/${clientId}/branch`, { branchId }),
    onSuccess: refresh, onError: fail,
  })

  return (
    <div>
      <h2 style={{ marginTop: 0 }}>Branches</h2>
      <p style={{ fontSize: 12, color: "var(--hf-text-secondary)", marginTop: -4 }}>
        For a practice with more than one office. A client is in one branch at most. Branches organise your clients and show how each office is doing; they do not change who can see a client. You only see clients you are allowed to see.
      </p>
      {error && <div role="alert" style={{ marginBottom: 10, fontSize: 13, color: "var(--hf-danger-text)" }}>{error}</div>}
      {canManage && (
        <div style={{ ...card, display: "flex", gap: 8, flexWrap: "wrap", alignItems: "center" }}>
          <input aria-label="Branch name" placeholder="Branch name, e.g. Johannesburg" value={form.name} maxLength={120} onChange={e => setForm({ ...form, name: e.target.value })} style={{ ...inp, minWidth: 220 }} />
          <input aria-label="Code" placeholder="Code (JHB)" value={form.code} maxLength={10} onChange={e => setForm({ ...form, code: e.target.value })} style={{ ...inp, width: 100 }} />
          <input aria-label="City" placeholder="City" value={form.city} maxLength={100} onChange={e => setForm({ ...form, city: e.target.value })} style={{ ...inp, width: 160 }} />
          <button style={btn} disabled={!form.name.trim() || create.isPending} onClick={() => create.mutate()}>Create branch</button>
        </div>
      )}
      {isLoading ? <div>Loading…</div> : branches.length === 0 ? (
        <div style={{ color: "var(--hf-text-secondary)", fontSize: 13 }}>No branches yet. A practice with one office does not need any.</div>
      ) : branches.map((b: any) => (
        <div key={b.id} style={{ ...card, opacity: b.active ? 1 : 0.7 }}>
          <div style={{ display: "flex", justifyContent: "space-between", alignItems: "baseline", gap: 8, flexWrap: "wrap" }}>
            <h3 style={{ margin: 0 }}>{branchLabel(b)}{b.city ? `, ${b.city}` : ""} <span style={{ fontWeight: 400, color: "var(--hf-text-secondary)", fontSize: 13 }}>({b.clientCount} client{b.clientCount === 1 ? "" : "s"}{b.active ? "" : ", switched off"})</span></h3>
            <div style={{ fontSize: 12, color: "var(--hf-text-secondary)" }}>
              {b.ficaIncomplete > 0 && <span style={{ marginRight: 12 }}>{b.ficaIncomplete} with FICA not complete</span>}
              {b.overdueDeadlines > 0 && <span style={{ color: "var(--hf-danger-text, #b91c1c)", fontWeight: 600 }}>{b.overdueDeadlines} overdue deadline{b.overdueDeadlines === 1 ? "" : "s"}</span>}
            </div>
          </div>
          <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 13, marginTop: 6 }}>
            <tbody>{b.members.map((m: any) => (
              <tr key={m.clientId}>
                <td style={{ padding: "5px 6px", borderTop: "1px solid var(--hf-border)" }}><button style={link} onClick={() => onNavigate?.("clients", m.clientId)}>{m.name}</button></td>
                <td style={{ padding: "5px 6px", borderTop: "1px solid var(--hf-border)" }}>{m.ficaCompleted ? "FICA complete" : "FICA not complete"}</td>
                <td style={{ padding: "5px 6px", borderTop: "1px solid var(--hf-border)" }}>{m.overdueDeadlines > 0 ? `${m.overdueDeadlines} overdue` : "No overdue deadlines"}</td>
                <td style={{ padding: "5px 6px", borderTop: "1px solid var(--hf-border)", textAlign: "right" }}>{canAssign && <button style={btn} onClick={() => assign.mutate({ clientId: m.clientId, branchId: null })}>Remove</button>}</td>
              </tr>))}</tbody>
          </table>
          <div style={{ display: "flex", gap: 8, marginTop: 8, flexWrap: "wrap" }}>
            {canAssign && b.active && (<>
              <select aria-label={`Add a client to ${b.name}`} value={addTo[b.id] ?? ""} onChange={e => setAddTo({ ...addTo, [b.id]: e.target.value })} style={{ ...inp, minWidth: 240 }}>
                <option value="">Add a client…</option>
                {free.map((c: any) => <option key={c.id} value={c.id}>{c.tradingName}</option>)}
              </select>
              <button style={btn} disabled={!addTo[b.id]} onClick={() => { assign.mutate({ clientId: addTo[b.id], branchId: b.id }); setAddTo({ ...addTo, [b.id]: "" }) }}>Add</button>
            </>)}
            {canManage && (<span style={{ marginLeft: "auto" }}>
              <button style={btn} disabled={toggle.isPending} onClick={() => toggle.mutate(b)}>{b.active ? "Switch off" : "Switch on"}</button>{" "}
              <button style={btn} disabled={remove.isPending} onClick={() => remove.mutate(b.id)}>Delete</button>
            </span>)}
          </div>
        </div>
      ))}
      {data && branches.length > 0 && <div style={{ fontSize: 12, color: "var(--hf-text-secondary)" }}>{data.clientsWithoutBranch} client{data.clientsWithoutBranch === 1 ? "" : "s"} you can see {data.clientsWithoutBranch === 1 ? "is" : "are"} not in a branch.</div>}
    </div>
  )
}
