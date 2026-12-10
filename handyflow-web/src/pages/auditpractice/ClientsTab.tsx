// The firm's client register: clients, their legal entities (with group structure) and contacts.
import { useState } from "react"
import { ClientLinkSection } from "./ClientLink"
import { ClientProfilePanel } from "./ProfilePanels"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermission } from "../../hooks/usePermission"
import { ENTITY_TYPES, emailProblem, nameProblem, parentChoices } from "./auditPractice.logic"

const BASE = "/api/v1/audit-practice"
const unwrap = (r: any) => r.data?.data ?? r.data
const inp: React.CSSProperties = { padding: "7px 10px", border: "1.5px solid var(--hf-border)", borderRadius: 7, fontSize: 13, background: "var(--hf-surface)", color: "var(--hf-text)" }
const btn: React.CSSProperties = { padding: "6px 12px", border: "1px solid var(--hf-border)", borderRadius: 7, background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer" }

interface Row { id: string; name: string; registrationNo: string | null; industry: string | null; status: string; entityCount: number }
interface Entity { id: string; name: string; registrationNo: string | null; entityType: string; country: string; currency: string; parentEntityId: string | null; active: boolean }
interface Contact { id: string; name: string; email: string | null; phone: string | null; jobTitle: string | null; primary: boolean }
interface Detail { id: string; name: string; registrationNo: string | null; industry: string | null; status: string; notes: string | null; entities: Entity[]; contacts: Contact[] }

export default function ClientsTab() {
  const qc = useQueryClient()
  const canManage = usePermission("AUDITPRACTICE_MANAGE") || usePermission("AUDITPRACTICE_ADMIN")
  const [open, setOpen] = useState<string | null>(null)
  const [name, setName] = useState("")
  const [regNo, setRegNo] = useState("")
  const [industry, setIndustry] = useState("")
  const [error, setError] = useState<string | null>(null)
  const list = useQuery<Row[]>({ queryKey: ["ap-clients"], queryFn: async () => unwrap(await apiClient.get(`${BASE}/clients`)) ?? [] })
  const fail = (e: any) => setError(e?.response?.data?.message ?? "Could not save. Please try again.")
  const create = useMutation({ mutationFn: () => apiClient.post(`${BASE}/clients`, { name: name.trim(), registrationNo: regNo.trim() || null, industry: industry.trim() || null }),
    onSuccess: () => { setName(""); setRegNo(""); setIndustry(""); setError(null); qc.invalidateQueries({ queryKey: ["ap-clients"] }) }, onError: fail })
  const problem = nameProblem("client", name)

  if (open) return <ClientDetailView id={open} canManage={canManage} onBack={() => { setOpen(null); qc.invalidateQueries({ queryKey: ["ap-clients"] }) }} />
  const rows = list.data ?? []
  return (
    <div style={{ maxWidth: 860 }}>
      <h2 style={{ fontSize: 16, fontWeight: 700, margin: "0 0 4px" }}>Clients</h2>
      <p style={{ fontSize: 13, color: "var(--hf-text-muted)", margin: "0 0 14px" }}>The audit clients of your firm, with their legal entities and contacts.</p>
      {list.isLoading && <p style={{ fontSize: 13 }}>Loading...</p>}
      {list.isError && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>Could not load the clients. Please try again.</p>}
      {error && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>{error}</p>}
      {list.data && rows.length === 0 && <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>No clients yet.</p>}
      {rows.map(c => (
        <div key={c.id} style={{ display: "flex", justifyContent: "space-between", gap: 12, padding: "10px 0", borderTop: "1px solid var(--hf-border-subtle)", fontSize: 13 }}>
          <span><strong>{c.name}</strong>{c.registrationNo ? ` · ${c.registrationNo}` : ""} · {c.entityCount} {c.entityCount === 1 ? "entity" : "entities"}{c.status === "INACTIVE" ? " · inactive" : ""}</span>
          <button style={btn} onClick={() => setOpen(c.id)}>Open</button>
        </div>
      ))}
      {canManage && (
        <div style={{ marginTop: 14, display: "flex", gap: 6, flexWrap: "wrap" }}>
          <input aria-label="New client name" style={{ ...inp, minWidth: 260 }} placeholder="Client name" value={name} onChange={e => setName(e.target.value)} />
          <input aria-label="New client registration number" style={{ ...inp, width: 190 }} placeholder="Registration no. (optional)" value={regNo} onChange={e => setRegNo(e.target.value)} />
          <input aria-label="New client industry" style={{ ...inp, width: 190 }} placeholder="Industry (optional)" value={industry} onChange={e => setIndustry(e.target.value)} />
          <button style={btn} disabled={!!problem || create.isPending} onClick={() => create.mutate()}>Add client</button>
          <div style={{ width: "100%", fontSize: 12, color: "var(--hf-text-muted)" }}>Only the name is needed. Open the client afterwards to add its legal entities (each with its own registration number, type, country and currency) and contacts.</div>
        </div>
      )}
    </div>
  )
}

function ClientDetailView({ id, canManage, onBack }: { id: string; canManage: boolean; onBack: () => void }) {
  const qc = useQueryClient()
  const [error, setError] = useState<string | null>(null)
  const q = useQuery<Detail>({ queryKey: ["ap-client", id], queryFn: async () => unwrap(await apiClient.get(`${BASE}/clients/${id}`)) })
  const refresh = () => { setError(null); qc.invalidateQueries({ queryKey: ["ap-client", id] }) }
  const fail = (e: any) => setError(e?.response?.data?.message ?? "Could not save. Please try again.")
  const [en, setEn] = useState({ name: "", entityType: "COMPANY", parent: "" })
  const [ct, setCt] = useState({ name: "", email: "", primary: false })
  const addEntity = useMutation({ mutationFn: () => apiClient.post(`${BASE}/clients/${id}/entities`, { name: en.name.trim(), entityType: en.entityType, parentEntityId: en.parent || null }),
    onSuccess: () => { setEn({ name: "", entityType: "COMPANY", parent: "" }); refresh() }, onError: fail })
  const setParent = useMutation({ mutationFn: (v: { e: Entity; parent: string }) => apiClient.put(`${BASE}/entities/${v.e.id}`, { ...v.e, parentEntityId: v.parent || null }), onSuccess: refresh, onError: fail })
  const addContact = useMutation({ mutationFn: () => apiClient.post(`${BASE}/clients/${id}/contacts`, { name: ct.name.trim(), email: ct.email.trim() || null, primary: ct.primary }),
    onSuccess: () => { setCt({ name: "", email: "", primary: false }); refresh() }, onError: fail })
  const c = q.data
  return (
    <div style={{ maxWidth: 860 }}>
      <button style={btn} onClick={onBack}>Back to clients</button>
      {q.isLoading && <p style={{ fontSize: 13 }}>Loading...</p>}
      {q.isError && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>Could not load this client. Please try again.</p>}
      {error && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>{error}</p>}
      {c && (<>
        <h2 style={{ fontSize: 16, fontWeight: 700, margin: "12px 0 2px" }}>{c.name}</h2>
        <p style={{ fontSize: 13, color: "var(--hf-text-muted)", margin: "0 0 14px" }}>{[c.registrationNo, c.industry, c.status === "INACTIVE" ? "Inactive" : null].filter(Boolean).join(" · ") || "No further details yet."}</p>

        <ClientProfilePanel clientId={id} canManage={canManage} />

        <h3 style={{ fontSize: 14, margin: "20px 0 6px" }}>Legal entities</h3>
        {c.entities.length === 0 && <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>No entities yet.</p>}
        {c.entities.map(e => (
          <div key={e.id} style={{ padding: "8px 0", borderTop: "1px solid var(--hf-border-subtle)", fontSize: 13, display: "flex", justifyContent: "space-between", gap: 12, flexWrap: "wrap" }}>
            <span><strong>{e.name}</strong> · {e.entityType} · {e.country} · {e.currency}</span>
            {canManage ? (
              <select aria-label={`Parent of ${e.name}`} style={inp} value={e.parentEntityId ?? ""} onChange={ev => setParent.mutate({ e, parent: ev.target.value })}>
                <option value="">No parent (top of group)</option>
                {parentChoices(c.entities, e.id).map(p => <option key={p.id} value={p.id}>Under {p.name}</option>)}
              </select>
            ) : <span style={{ color: "var(--hf-text-muted)" }}>{e.parentEntityId ? `Under ${c.entities.find(p => p.id === e.parentEntityId)?.name ?? "another entity"}` : "Top of group"}</span>}
          </div>
        ))}
        {canManage && (
          <div style={{ margin: "10px 0 20px", display: "flex", gap: 6, flexWrap: "wrap" }}>
            <input aria-label="New entity name" style={{ ...inp, minWidth: 220 }} placeholder="Entity name" value={en.name} onChange={e => setEn({ ...en, name: e.target.value })} />
            <select aria-label="Entity type" style={inp} value={en.entityType} onChange={e => setEn({ ...en, entityType: e.target.value })}>{ENTITY_TYPES.map(t => <option key={t}>{t}</option>)}</select>
            <select aria-label="Parent entity" style={inp} value={en.parent} onChange={e => setEn({ ...en, parent: e.target.value })}>
              <option value="">No parent</option>{c.entities.map(p => <option key={p.id} value={p.id}>Under {p.name}</option>)}
            </select>
            <button style={btn} disabled={!!nameProblem("entity", en.name) || addEntity.isPending} onClick={() => addEntity.mutate()}>Add entity</button>
          </div>
        )}

        <h3 style={{ fontSize: 14, margin: "0 0 6px" }}>Contacts</h3>
        {c.contacts.length === 0 && <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>No contacts yet.</p>}
        {c.contacts.map(k => (
          <div key={k.id} style={{ padding: "8px 0", borderTop: "1px solid var(--hf-border-subtle)", fontSize: 13 }}>
            <strong>{k.name}</strong>{k.primary ? " · primary contact" : ""}{k.email ? ` · ${k.email}` : ""}{k.jobTitle ? ` · ${k.jobTitle}` : ""}
          </div>
        ))}
        {canManage && (
          <div style={{ marginTop: 10, display: "flex", gap: 6, flexWrap: "wrap", alignItems: "center" }}>
            <input aria-label="New contact name" style={inp} placeholder="Contact name" value={ct.name} onChange={e => setCt({ ...ct, name: e.target.value })} />
            <input aria-label="New contact email" style={inp} placeholder="Email (optional)" value={ct.email} onChange={e => setCt({ ...ct, email: e.target.value })} />
            <label style={{ fontSize: 12 }}><input type="checkbox" checked={ct.primary} onChange={e => setCt({ ...ct, primary: e.target.checked })} /> Primary</label>
            <button style={btn} disabled={!!nameProblem("contact", ct.name) || !!emailProblem(ct.email) || addContact.isPending} onClick={() => addContact.mutate()}>Add contact</button>
          </div>
        )}

        <ClientLinkSection clientId={id} canManage={canManage} active={c.status === "ACTIVE"} />
      </>)}
    </div>
  )
}
