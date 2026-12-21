// src/pages/complianceservices/ClientOverviewTab.tsx
//
// One page for a client: who looks after it, what is coming up, what is open, and the steps still to do to get it working.
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { useState } from "react"
import { apiClient } from "../../api/client"
import { staffName, type Staff } from "./flowRules"

interface Step { id: string; label: string; done: boolean; tab: string }
interface Item { id: string; dueDate: string; type: string; description: string | null; status: string; overdue: boolean }
interface Overview {
  clientId: string; ownerUserId: string | null; openDeadlines: number; overdueDeadlines: number; next: Item[]; openRequests: number
  activeAgreements: number; nextBilling: string | null; setup: Step[]; setupDone: number
}

const unwrap = <T,>(r: { data: unknown }): T => ((r.data as { data?: T })?.data ?? r.data) as T
const errText = (e: unknown): string => {
  const x = e as { response?: { data?: { message?: string } }; message?: string }
  return x?.response?.data?.message ?? x?.message ?? "Something went wrong"
}
const card: React.CSSProperties = { border: "1px solid var(--hf-border)", borderRadius: 10, padding: "12px 14px" }
const tile: React.CSSProperties = { ...card, flex: "1 1 150px", display: "grid", gap: 2 }
const ghost: React.CSSProperties = { padding: "5px 10px", border: "1px solid var(--hf-border)", borderRadius: 8, background: "transparent", color: "var(--hf-text-muted)", fontSize: 12, cursor: "pointer" }

export default function ClientOverviewTab({ clientId, canManage, onGo }: { clientId: string; canManage: boolean; onGo: (tab: string) => void }) {
  const qc = useQueryClient()
  const [error, setError] = useState("")
  const base = `/api/v1/compliance-services/clients/${clientId}`
  const { data, isLoading } = useQuery<Overview>({ queryKey: ["cs-overview", clientId], queryFn: async () => unwrap<Overview>(await apiClient.get(`${base}/overview`)) })
  const { data: staff = [] } = useQuery<Staff[]>({
    queryKey: ["cs-staff"],
    queryFn: async () => { const d = unwrap<Staff[] | { content?: Staff[] }>(await apiClient.get("/api/v1/identity/users")); return Array.isArray(d) ? d : d?.content ?? [] },
    retry: false,
  })
  const setOwner = useMutation({
    mutationFn: (userId: string | null) => apiClient.put(`${base}/owner`, { userId }),
    onSuccess: () => { setError(""); qc.invalidateQueries({ queryKey: ["cs-overview", clientId] }); qc.invalidateQueries({ queryKey: ["cs-client", clientId] }); qc.invalidateQueries({ queryKey: ["cs-clients"] }) },
    onError: (e: unknown) => setError(errText(e)),
  })

  if (isLoading || !data) return <div style={{ fontSize: 13, color: "var(--hf-text-faint)" }}>Loading...</div>
  const todo = data.setup.filter(s => !s.done)

  return (
    <div style={{ display: "grid", gap: 14 }}>
      <div style={{ display: "flex", gap: 10, flexWrap: "wrap" }}>
        <div style={tile}><div style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>Open deadlines</div><div style={{ fontSize: 20, fontWeight: 700, color: "var(--hf-text)" }}>{data.openDeadlines}</div></div>
        <div style={tile}><div style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>Overdue</div><div style={{ fontSize: 20, fontWeight: 700, color: data.overdueDeadlines > 0 ? "var(--hf-danger-text, #c0392b)" : "var(--hf-text)" }}>{data.overdueDeadlines}</div></div>
        <div style={tile}><div style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>Open document requests</div><div style={{ fontSize: 20, fontWeight: 700, color: "var(--hf-text)" }}>{data.openRequests}</div></div>
        <div style={tile}><div style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>Active agreements</div><div style={{ fontSize: 20, fontWeight: 700, color: "var(--hf-text)" }}>{data.activeAgreements}</div>{data.nextBilling && <div style={{ fontSize: 12, color: "var(--hf-text-muted)" }}>Next bill {data.nextBilling}</div>}</div>
      </div>

      <div style={card}>
        <label htmlFor="cs-owner" style={{ fontSize: 12, fontWeight: 600, color: "var(--hf-text-muted)" }}>Looked after by</label>
        {canManage ? (
          <div style={{ display: "flex", gap: 8, marginTop: 4 }}>
            <select id="cs-owner" value={data.ownerUserId ?? ""} disabled={setOwner.isPending} onChange={e => setOwner.mutate(e.target.value || null)}
              style={{ padding: "6px 8px", border: "1px solid var(--hf-border)", borderRadius: 8, fontSize: 13, background: "var(--hf-surface)", color: "var(--hf-text)" }}>
              <option value="">Nobody yet</option>
              {data.ownerUserId && !staff.some(s => s.id === data.ownerUserId) && <option value={data.ownerUserId}>Someone who is no longer listed</option>}
              {staff.map(s => <option key={s.id} value={s.id}>{staffName(s)}</option>)}
            </select>
          </div>
        ) : <div style={{ fontSize: 13, color: "var(--hf-text)" }}>{staffName(staff.find(s => s.id === data.ownerUserId)) || "Nobody yet"}</div>}
        {error && <div role="alert" style={{ fontSize: 12, color: "var(--hf-danger-text, #c0392b)", marginTop: 4 }}>{error}</div>}
      </div>

      <div style={card}>
        <div style={{ fontSize: 13, fontWeight: 700, color: "var(--hf-text)", marginBottom: 6 }}>Coming up</div>
        {data.next.length === 0 && <div style={{ fontSize: 13, color: "var(--hf-text-faint)" }}>No open deadlines.</div>}
        {data.next.map(d => (
          <div key={d.id} style={{ display: "flex", gap: 10, fontSize: 13, color: "var(--hf-text)", padding: "2px 0" }}>
            <span style={{ fontWeight: 600, minWidth: 90 }}>{d.dueDate}</span>
            <span style={{ flex: 1 }}>{d.description ?? d.type}</span>
            {d.overdue && <span style={{ color: "var(--hf-danger-text, #c0392b)", fontSize: 12 }}>Overdue</span>}
          </div>
        ))}
        {data.openDeadlines > data.next.length && <button style={{ ...ghost, marginTop: 6 }} onClick={() => onGo("deadlines")}>See all {data.openDeadlines}</button>}
      </div>

      <div style={card}>
        <div style={{ fontSize: 13, fontWeight: 700, color: "var(--hf-text)", marginBottom: 6 }}>Setting up this client: {data.setupDone} of {data.setup.length} done</div>
        {todo.length === 0 && <div style={{ fontSize: 13, color: "var(--hf-text-faint)" }}>Everything is set up.</div>}
        {data.setup.map(s => (
          <div key={s.id} style={{ display: "flex", gap: 10, alignItems: "center", fontSize: 13, padding: "2px 0", color: s.done ? "var(--hf-text-faint)" : "var(--hf-text)" }}>
            <span aria-hidden>{s.done ? "✓" : "○"}</span>
            <span style={{ flex: 1, textDecoration: s.done ? "line-through" : "none" }}>{s.label}</span>
            {!s.done && s.tab !== "overview" && <button style={ghost} onClick={() => onGo(s.tab)}>Go</button>}
          </div>
        ))}
      </div>
    </div>
  )
}
