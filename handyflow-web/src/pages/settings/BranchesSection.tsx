// src/pages/settings/BranchesSection.tsx
//
// Branches: each has its own number series for quotes and invoices (for example ZETA-JHB-INV-00001). People can be limited to some branches,
// and then see only those branches' quotes and invoices.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { cleanCode, codeError, nameError, readBranches, type Branch } from "../invoicing/branches.logic"

const URL = "/api/v1/invoicing/branches"
const apiMsg = (e: unknown, fallback: string) => (e as { response?: { data?: { message?: string } } })?.response?.data?.message ?? fallback
const input: React.CSSProperties = { padding: "8px 11px", border: "1px solid var(--hf-border)", borderRadius: 8, fontSize: 14, boxSizing: "border-box", color: "var(--hf-text)", background: "var(--hf-surface)" }
const btn: React.CSSProperties = { padding: "7px 14px", borderRadius: 8, fontSize: 13, fontWeight: 600, cursor: "pointer", border: "none", background: "var(--hf-primary)", color: "var(--hf-text-on-solid)" }
const ghost: React.CSSProperties = { ...btn, background: "var(--hf-surface-muted)", color: "var(--hf-text)", border: "1px solid var(--hf-border)" }

interface Person { id: string; firstName?: string; lastName?: string; email?: string }
const personName = (p: Person) => [p.firstName, p.lastName].filter(Boolean).join(" ") || p.email || p.id

export default function BranchesSection() {
  const qc = useQueryClient()
  const [code, setCode] = useState("")
  const [name, setName] = useState("")
  const [err, setErr] = useState("")
  const [open, setOpen] = useState<string | null>(null)
  const refresh = () => { qc.invalidateQueries({ queryKey: ["branches"] }) }
  const { data: branches = [] } = useQuery<Branch[]>({
    queryKey: ["branches"], staleTime: 15_000,
    queryFn: async () => { const r = await apiClient.get(URL); return readBranches(r.data?.data ?? r.data) },
  })
  const { data: people = [] } = useQuery<Person[]>({
    queryKey: ["branch-people"], staleTime: 60_000, retry: false,
    queryFn: async () => { const r = await apiClient.get("/api/v1/identity/users"); const d = r.data?.data ?? r.data; return Array.isArray(d) ? d : Array.isArray(d?.content) ? d.content : [] },
  })
  const add = useMutation({
    mutationFn: () => apiClient.post(URL, { code: cleanCode(code), name: name.trim() }),
    onSuccess: () => { setCode(""); setName(""); setErr(""); refresh() },
    onError: e => setErr(apiMsg(e, "Could not add the branch")),
  })
  const edit = useMutation({
    mutationFn: (b: { id: string; name: string; active: boolean }) => apiClient.put(`${URL}/${b.id}`, { name: b.name, active: b.active }),
    onSuccess: () => { setErr(""); refresh() }, onError: e => setErr(apiMsg(e, "Could not save the branch")),
  })
  const assign = useMutation({
    mutationFn: (b: { id: string; userIds: string[] }) => apiClient.put(`${URL}/${b.id}/users`, { userIds: b.userIds }),
    onSuccess: () => { setErr(""); refresh() }, onError: e => setErr(apiMsg(e, "Could not save the people")),
  })
  const submit = () => { const m = codeError(code) ?? nameError(name); if (m) setErr(m); else { setErr(""); add.mutate() } }

  return (
    <div>
      <div style={{ fontSize: 13, color: "var(--hf-text-secondary)", marginBottom: 12 }}>
        A branch has its own number series, so each branch's quotes and invoices are numbered separately (for example ZETA-JHB-INV-00001). Pick the branch when you write a document.
        A person you assign to a branch can use and see only that branch's quotes and invoices; people not assigned to any branch see everything. The code cannot be changed once documents carry it.
      </div>
      {branches.length > 0 && (
        <div style={{ display: "grid", gap: 8, marginBottom: 14 }}>
          {branches.map(b => (
            <div key={b.id} style={{ border: "1px solid var(--hf-border)", borderRadius: 8, padding: "10px 12px" }}>
              <div style={{ display: "flex", gap: 10, alignItems: "center", flexWrap: "wrap" }}>
                <strong style={{ fontSize: 14 }}>{b.code}</strong>
                <span style={{ fontSize: 14 }}>{b.name}</span>
                {!b.active && <span style={{ fontSize: 12, color: "var(--hf-text-faint)" }}>Switched off</span>}
                <span style={{ fontSize: 12, color: "var(--hf-text-faint)" }}>{b.userIds.length === 0 ? "No one limited to it" : `${b.userIds.length} limited to it`}</span>
                <span style={{ flex: 1 }} />
                <button style={ghost} onClick={() => edit.mutate({ id: b.id, name: b.name, active: !b.active })}>{b.active ? "Switch off" : "Switch on"}</button>
                <button style={ghost} onClick={() => setOpen(open === b.id ? null : b.id)}>{open === b.id ? "Close" : "People"}</button>
              </div>
              {open === b.id && (
                <div style={{ marginTop: 10, display: "grid", gap: 6 }}>
                  {people.length === 0 && <span style={{ fontSize: 13, color: "var(--hf-text-muted)" }}>No people found.</span>}
                  {people.map(p => (
                    <label key={p.id} style={{ fontSize: 13, display: "flex", gap: 8, alignItems: "center" }}>
                      <input type="checkbox" checked={b.userIds.includes(p.id)} aria-label={`${personName(p)} on ${b.code}`}
                        onChange={e => assign.mutate({ id: b.id, userIds: e.target.checked ? [...b.userIds, p.id] : b.userIds.filter(u => u !== p.id) })} />
                      {personName(p)}
                    </label>
                  ))}
                </div>
              )}
            </div>
          ))}
        </div>
      )}
      <div style={{ display: "flex", gap: 8, flexWrap: "wrap", alignItems: "center" }}>
        <input aria-label="Branch code" placeholder="Code (JHB)" maxLength={6} value={code} onChange={e => setCode(e.target.value)} style={{ ...input, width: 110 }} />
        <input aria-label="Branch name" placeholder="Name (Johannesburg)" maxLength={100} value={name} onChange={e => setName(e.target.value)} style={{ ...input, width: 220 }} />
        <button style={btn} onClick={submit} disabled={add.isPending}>{add.isPending ? "Adding..." : "Add branch"}</button>
      </div>
      {err && <div role="alert" style={{ fontSize: 13, color: "var(--hf-danger-text)", marginTop: 10 }}>{err}</div>}
    </div>
  )
}
