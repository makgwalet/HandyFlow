// The firm itself: profile, offices and staff with their firm roles.
import { useState, useEffect } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { usePermission } from "../../hooks/usePermission"
import { SecurityIncidents } from "./SecurityIncidents"
import { FIRM_ROLES, emailProblem, nameProblem, roleLabel } from "./auditPractice.logic"

const BASE = "/api/v1/audit-practice"
const unwrap = (r: any) => r.data?.data ?? r.data
const inp: React.CSSProperties = { padding: "7px 10px", border: "1.5px solid var(--hf-border)", borderRadius: 7, fontSize: 13, background: "var(--hf-surface)", color: "var(--hf-text)" }
const btn: React.CSSProperties = { padding: "6px 12px", border: "1px solid var(--hf-border)", borderRadius: 7, background: "var(--hf-surface)", fontSize: 12, fontWeight: 600, cursor: "pointer" }

interface Firm { name: string; registrationNo: string | null; professionalBodyNo: string | null; address: string | null; email: string | null; phone: string | null }
interface Office { id: string; name: string; address: string | null; active: boolean }
interface Member { id: string; userId: string; userName: string; role: string; officeId: string | null; active: boolean }
interface UserRow { id: string; name: string; email: string }

export default function FirmTab() {
  const qc = useQueryClient()
  const admin = usePermission("AUDITPRACTICE_ADMIN")
  const manage = usePermission("AUDITPRACTICE_MANAGE") || admin
  const [error, setError] = useState<string | null>(null)
  const [saved, setSaved] = useState(false)
  const firm = useQuery<Firm | null>({ queryKey: ["ap-firm"], queryFn: async () => unwrap(await apiClient.get(`${BASE}/firm`)) ?? null })
  const offices = useQuery<Office[]>({ queryKey: ["ap-offices"], queryFn: async () => unwrap(await apiClient.get(`${BASE}/offices`)) ?? [] })
  const members = useQuery<Member[]>({ queryKey: ["ap-members"], queryFn: async () => unwrap(await apiClient.get(`${BASE}/members`)) ?? [] })
  const users = useQuery<UserRow[]>({ queryKey: ["ap-users"], enabled: admin, queryFn: async () => unwrap(await apiClient.get(`${BASE}/users`)) ?? [] })
  const [f, setF] = useState<Firm>({ name: "", registrationNo: "", professionalBodyNo: "", address: "", email: "", phone: "" })
  useEffect(() => { if (firm.data) setF({ ...firm.data, registrationNo: firm.data.registrationNo ?? "", professionalBodyNo: firm.data.professionalBodyNo ?? "", address: firm.data.address ?? "", email: firm.data.email ?? "", phone: firm.data.phone ?? "" }) }, [firm.data])
  const [office, setOffice] = useState("")
  const [mem, setMem] = useState({ userId: "", role: "SENIOR_AUDITOR" })
  const fail = (e: any) => { setSaved(false); setError(e?.response?.data?.message ?? "Could not save. Please try again.") }
  const saveFirm = useMutation({ mutationFn: () => apiClient.put(`${BASE}/firm`, f), onSuccess: () => { setError(null); setSaved(true); qc.invalidateQueries({ queryKey: ["ap-firm"] }) }, onError: fail })
  const addOffice = useMutation({ mutationFn: () => apiClient.post(`${BASE}/offices`, { name: office.trim() }), onSuccess: () => { setOffice(""); setError(null); qc.invalidateQueries({ queryKey: ["ap-offices"] }) }, onError: fail })
  const addMember = useMutation({ mutationFn: () => apiClient.post(`${BASE}/members`, mem), onSuccess: () => { setError(null); qc.invalidateQueries({ queryKey: ["ap-members"] }) }, onError: fail })
  const setActive = useMutation({ mutationFn: (m: Member) => apiClient.put(`${BASE}/members/${m.id}/active`, { active: !m.active }), onSuccess: () => qc.invalidateQueries({ queryKey: ["ap-members"] }), onError: fail })
  const field = (label: string, key: keyof Firm) => (
    <label style={{ fontSize: 12, display: "flex", flexDirection: "column", gap: 3 }}>{label}
      <input style={inp} disabled={!admin} value={(f[key] as string) ?? ""} onChange={e => { setSaved(false); setF({ ...f, [key]: e.target.value }) }} />
    </label>
  )
  const problem = nameProblem("firm", f.name) ?? emailProblem(f.email ?? "")
  return (
    <div style={{ maxWidth: 860 }}>
      <h2 style={{ fontSize: 16, fontWeight: 700, margin: "0 0 4px" }}>Firm</h2>
      <p style={{ fontSize: 13, color: "var(--hf-text-muted)", margin: "0 0 14px" }}>Your firm's details, offices and who holds which role in the firm.</p>
      {error && <p role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)" }}>{error}</p>}
      <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fit,minmax(220px,1fr))", gap: 10 }}>
        {field("Firm name", "name")}{field("Registration number", "registrationNo")}{field("Professional body number", "professionalBodyNo")}
        {field("Address", "address")}{field("Email", "email")}{field("Phone", "phone")}
      </div>
      {admin && <div style={{ marginTop: 10 }}><button style={btn} disabled={!!problem || saveFirm.isPending} onClick={() => saveFirm.mutate()}>Save firm details</button>{saved && <span style={{ fontSize: 12, marginLeft: 8 }}>Saved.</span>}</div>}

      <h3 style={{ fontSize: 14, margin: "22px 0 6px" }}>Offices</h3>
      {offices.data && offices.data.length === 0 && <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>No offices yet.</p>}
      {(offices.data ?? []).map(o => <div key={o.id} style={{ padding: "6px 0", borderTop: "1px solid var(--hf-border-subtle)", fontSize: 13 }}>{o.name}{o.active ? "" : " · closed"}</div>)}
      {manage && <div style={{ marginTop: 8, display: "flex", gap: 6 }}>
        <input aria-label="New office name" style={inp} placeholder="Office name" value={office} onChange={e => setOffice(e.target.value)} />
        <button style={btn} disabled={!!nameProblem("office", office, 120) || addOffice.isPending} onClick={() => addOffice.mutate()}>Add office</button>
      </div>}

      <h3 style={{ fontSize: 14, margin: "22px 0 6px" }}>Staff and roles</h3>
      {members.data && members.data.length === 0 && <p style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>No firm roles given yet.</p>}
      {(members.data ?? []).map(m => (
        <div key={m.id} style={{ display: "flex", justifyContent: "space-between", gap: 12, padding: "6px 0", borderTop: "1px solid var(--hf-border-subtle)", fontSize: 13 }}>
          <span><strong>{m.userName || "Unknown user"}</strong> · {roleLabel(m.role)}{m.active ? "" : " · inactive"}</span>
          {admin && <button style={btn} disabled={setActive.isPending} onClick={() => setActive.mutate(m)}>{m.active ? "Switch off" : "Switch on"}</button>}
        </div>
      ))}
      {admin && <div style={{ marginTop: 8, display: "flex", gap: 6, flexWrap: "wrap" }}>
        <select aria-label="Person" style={inp} value={mem.userId} onChange={e => setMem({ ...mem, userId: e.target.value })}>
          <option value="">Choose a person</option>{(users.data ?? []).map(u => <option key={u.id} value={u.id}>{u.name || u.email}</option>)}
        </select>
        <select aria-label="Firm role" style={inp} value={mem.role} onChange={e => setMem({ ...mem, role: e.target.value })}>{FIRM_ROLES.map(r => <option key={r.value} value={r.value}>{r.label}</option>)}</select>
        <button style={btn} disabled={!mem.userId || addMember.isPending} onClick={() => addMember.mutate()}>Give role</button>
      </div>}
      {manage && <SecurityIncidents />}
      <p style={{ fontSize: 12, color: "var(--hf-text-faint)", marginTop: 10 }}>Firm roles describe who does what in the firm. They do not yet change what a person can open; that is still set by their access role.</p>
    </div>
  )
}
