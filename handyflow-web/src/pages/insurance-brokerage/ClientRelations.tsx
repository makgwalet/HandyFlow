// The people around a client and the groups it belongs to, shown on the client screen.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { errorText } from "../../api/projectDocs"
import { usePermissions } from "../../hooks/usePermission"
import { toast } from "../../store/toast.store"
import { Btn, Dialog, ErrorLine, Pill, day, muted, th, td } from "../projects/tabs/pmKit"
import { Input, Pick } from "../insurance/parts"
import { BASE } from "./lookups"
import { CHANNELS, GROUP_ROLES, GROUP_TYPES, PERSON_ROLES, labelFor, memberLine, personProblem, reachLine, type PersonForm } from "./relationships.logic"

interface Person { id: string; fullName: string; role: string; email: string | null; phone: string | null; preferredChannel: string | null; primary: boolean; authorisedToInstruct: boolean; notes: string | null; endedOn: string | null }
interface Group { id: string; name: string; groupType: string; members: { clientId: string; clientName: string; memberRole: string }[] }

export function PeoplePanel({ clientId }: { clientId: string }) {
  const canWrite = usePermissions(["INSURANCEBROKERAGE_MANAGE", "INSURANCEBROKERAGE_ADMIN"])
  const qc = useQueryClient()
  const key = ["ib-people-of", clientId]
  const [editing, setEditing] = useState<Person | "new" | null>(null)
  const { data, isError, isLoading } = useQuery({ queryKey: key, queryFn: async () => (await apiClient.get(`${BASE}/clients/${clientId}/people`)).data as Person[] })
  const refresh = () => qc.invalidateQueries({ queryKey: key })
  const end = useMutation({
    mutationFn: (p: Person) => apiClient.post(`${BASE}/people/${p.id}/end`),
    onSuccess: () => { toast.success("Person ended"); refresh() },
    onError: async e => toast.error(await errorText(e, "Could not end that person")),
  })
  const rows = data ?? []
  return (
    <>
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", margin: "16px 0 6px" }}>
        <div style={{ fontSize: 13, fontWeight: 700 }}>People</div>
        {canWrite && <Btn small onClick={() => setEditing("new")}>Add person</Btn>}
      </div>
      {isError ? <div style={muted}>Could not load the people.</div> : rows.length === 0 ? <div style={muted}>{isLoading ? "Loading…" : "No other people recorded. Add directors, trustees, a spouse or anyone authorised to instruct."}</div> : (
        <div style={{ overflowX: "auto" }}><table style={{ width: "100%", borderCollapse: "collapse" }}>
          <thead><tr><th style={th}>Name</th><th style={th}>Role</th><th style={th}>Reach</th><th /></tr></thead>
          <tbody>{rows.map(p => (
            <tr key={p.id} style={{ opacity: p.endedOn ? 0.55 : 1 }}>
              <td style={td}><b>{p.fullName}</b>{p.primary && <> <Pill tone="info">Main contact</Pill></>}{p.authorisedToInstruct && <> <Pill tone="success">May instruct</Pill></>}</td>
              <td style={td}>{labelFor(PERSON_ROLES, p.role)}{p.endedOn && <div style={muted}>Ended {day(p.endedOn)}</div>}</td>
              <td style={td}>{reachLine(p)}</td>
              <td style={{ ...td, textAlign: "right", whiteSpace: "nowrap" }}>{canWrite && !p.endedOn && <>
                <Btn small onClick={() => setEditing(p)}>Edit</Btn>{" "}<Btn small disabled={end.isPending} onClick={() => end.mutate(p)}>End</Btn></>}</td>
            </tr>))}</tbody></table></div>)}
      {editing && <PersonDialog clientId={clientId} person={editing === "new" ? null : editing} onClose={() => setEditing(null)} onSaved={refresh} />}
    </>
  )
}

function PersonDialog({ clientId, person, onClose, onSaved }: { clientId: string; person: Person | null; onClose: () => void; onSaved: () => void }) {
  const [f, setF] = useState<PersonForm>({ fullName: person?.fullName ?? "", role: person?.role ?? "CONTACT", email: person?.email ?? "", phone: person?.phone ?? "",
    preferredChannel: person?.preferredChannel ?? "", notes: person?.notes ?? "" })
  const [primary, setPrimary] = useState(person?.primary ?? false), [instruct, setInstruct] = useState(person?.authorisedToInstruct ?? false), [err, setErr] = useState("")
  const problem = personProblem(f)
  const save = useMutation({
    mutationFn: () => {
      const body = { ...f, primary, authorisedToInstruct: instruct }
      return person ? apiClient.put(`${BASE}/people/${person.id}`, body) : apiClient.post(`${BASE}/clients/${clientId}/people`, body)
    },
    onSuccess: () => { toast.success("Person saved"); onSaved(); onClose() },
    onError: async e => setErr(await errorText(e, "Could not save this person")),
  })
  const set = (k: keyof PersonForm) => (v: string) => setF(prev => ({ ...prev, [k]: v }))
  return (
    <Dialog title={person ? "Change person" : "Add person"} onClose={onClose} width={520}
      footer={<><Btn onClick={onClose}>Cancel</Btn><Btn kind="primary" disabled={!!problem || save.isPending} onClick={() => { setErr(""); save.mutate() }}>{save.isPending ? "Saving…" : "Save"}</Btn></>}>
      <Input label="Full name" value={f.fullName} onChange={set("fullName")} autoFocus />
      <Pick label="Relationship to the client" value={f.role} onChange={set("role")} options={PERSON_ROLES} />
      <Input label="Email" value={f.email} onChange={set("email")} />
      <Input label="Phone" value={f.phone} onChange={set("phone")} />
      <Pick label="Prefers to be contacted by" value={f.preferredChannel} onChange={set("preferredChannel")} blank="No preference" options={CHANNELS} />
      <label style={{ display: "flex", gap: 8, fontSize: 13, margin: "8px 0" }}><input type="checkbox" checked={primary} onChange={e => setPrimary(e.target.checked)} />Main contact for this client</label>
      <label style={{ display: "flex", gap: 8, fontSize: 13, margin: "8px 0" }}><input type="checkbox" checked={instruct} onChange={e => setInstruct(e.target.checked)} />May give instructions on the client's behalf</label>
      <Input label="Notes" value={f.notes} onChange={set("notes")} />
      <div style={muted}>Do not record identity numbers here.</div>
      {problem && f.fullName && <div style={muted}>{problem}</div>}
      {err && <ErrorLine text={err} />}
    </Dialog>
  )
}

export function GroupsPanel({ clientId, clientName }: { clientId: string; clientName: string }) {
  const canWrite = usePermissions(["INSURANCEBROKERAGE_MANAGE", "INSURANCEBROKERAGE_ADMIN"])
  const qc = useQueryClient()
  const key = ["ib-groups-of", clientId]
  const [starting, setStarting] = useState(false), [adding, setAdding] = useState<Group | null>(null)
  const { data, isError, isLoading } = useQuery({ queryKey: key, queryFn: async () => (await apiClient.get(`${BASE}/clients/${clientId}/groups`)).data as Group[] })
  const refresh = () => qc.invalidateQueries({ queryKey: key })
  const leave = useMutation({
    mutationFn: (g: Group) => apiClient.delete(`${BASE}/client-groups/${g.id}/members/${clientId}`),
    onSuccess: () => { toast.success("Removed from the group"); refresh() },
    onError: async e => toast.error(await errorText(e, "Could not remove this client")),
  })
  const rows = data ?? []
  return (
    <>
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", margin: "16px 0 6px" }}>
        <div style={{ fontSize: 13, fontWeight: 700 }}>Groups</div>
        {canWrite && <Btn small onClick={() => setStarting(true)}>Start a group</Btn>}
      </div>
      {isError ? <div style={muted}>Could not load the groups.</div> : rows.length === 0 ? <div style={muted}>{isLoading ? "Loading…" : "Not in a group. Use a group for a family or a holding company and its subsidiaries."}</div> : rows.map(g => (
        <div key={g.id} style={{ border: "1px solid var(--border, #e5e7eb)", borderRadius: 8, padding: "8px 12px", marginBottom: 8 }}>
          <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center" }}>
            <div><b>{g.name}</b> <span style={muted}>{labelFor(GROUP_TYPES, g.groupType)}</span></div>
            {canWrite && <div><Btn small onClick={() => setAdding(g)}>Add client</Btn>{" "}<Btn small disabled={leave.isPending} onClick={() => leave.mutate(g)}>Leave group</Btn></div>}
          </div>
          <div style={{ ...muted, marginTop: 4 }}>{g.members.map(memberLine).join(" · ")}</div>
        </div>))}
      {starting && <StartGroupDialog clientId={clientId} clientName={clientName} onClose={() => setStarting(false)} onSaved={refresh} />}
      {adding && <AddMemberDialog group={adding} onClose={() => setAdding(null)} onSaved={refresh} />}
    </>
  )
}

function StartGroupDialog({ clientId, clientName, onClose, onSaved }: { clientId: string; clientName: string; onClose: () => void; onSaved: () => void }) {
  const [name, setName] = useState(""), [type, setType] = useState("FAMILY"), [role, setRole] = useState("PRINCIPAL"), [err, setErr] = useState("")
  const save = useMutation({
    mutationFn: () => apiClient.post(`${BASE}/client-groups`, { name, groupType: type, clientId, memberRole: role }),
    onSuccess: () => { toast.success("Group started"); onSaved(); onClose() },
    onError: async e => setErr(await errorText(e, "Could not start the group")),
  })
  return (
    <Dialog title="Start a group" onClose={onClose} width={480}
      footer={<><Btn onClick={onClose}>Cancel</Btn><Btn kind="primary" disabled={!name.trim() || save.isPending} onClick={() => { setErr(""); save.mutate() }}>{save.isPending ? "Saving…" : "Start"}</Btn></>}>
      <Input label="Group name" value={name} onChange={setName} autoFocus />
      <Pick label="Type of group" value={type} onChange={setType} options={GROUP_TYPES} />
      <Pick label={`${clientName}'s role`} value={role} onChange={setRole} options={GROUP_ROLES} />
      {err && <ErrorLine text={err} />}
    </Dialog>
  )
}

function AddMemberDialog({ group, onClose, onSaved }: { group: Group; onClose: () => void; onSaved: () => void }) {
  const clients = useQuery({ queryKey: ["ib-clients-picker"], queryFn: async () => (await apiClient.get(`${BASE}/clients/all`)).data as { id: string; clientName: string }[] })
  const [who, setWho] = useState(""), [role, setRole] = useState("MEMBER"), [err, setErr] = useState("")
  const taken = new Set(group.members.map(m => m.clientId))
  const save = useMutation({
    mutationFn: () => apiClient.post(`${BASE}/client-groups/${group.id}/members`, { clientId: who, memberRole: role }),
    onSuccess: () => { toast.success("Client added to the group"); onSaved(); onClose() },
    onError: async e => setErr(await errorText(e, "Could not add the client")),
  })
  return (
    <Dialog title={`Add a client to ${group.name}`} onClose={onClose} width={480}
      footer={<><Btn onClick={onClose}>Cancel</Btn><Btn kind="primary" disabled={!who || save.isPending} onClick={() => { setErr(""); save.mutate() }}>{save.isPending ? "Saving…" : "Add"}</Btn></>}>
      {clients.isError ? <div style={muted}>Could not load the clients.</div>
        : <Pick label="Client" value={who} onChange={setWho} blank="Choose a client" options={(clients.data ?? []).filter(c => !taken.has(c.id)).map(c => [c.id, c.clientName] as const)} />}
      <Pick label="Role in the group" value={role} onChange={setRole} options={GROUP_ROLES} />
      {err && <ErrorLine text={err} />}
    </Dialog>
  )
}
