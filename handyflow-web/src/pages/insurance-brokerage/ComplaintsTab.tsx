// Client complaints: what was received, who handles it and how it ended. The register sets no response-time targets and claims no standard is met.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { errorText } from "../../api/projectDocs"
import { usePermissions } from "../../hooks/usePermission"
import { toast } from "../../store/toast.store"
import { Btn, Dialog, Empty, ErrorLine, Pill, SectionTitle, card, day, muted, th, td } from "../projects/tabs/pmKit"
import { Input, Pick } from "../insurance/parts"
import { BASE, useLookups } from "./lookups"
import { adviserLabel, type Person } from "./adviser.logic"
import { STATUSES, STATUS_TONE, complaintProblem, complaintRequest, daysOpenText, nextMove, noteProblem, registerLine, statusLabel, type ComplaintForm } from "./complaints.logic"

interface C { id: string; clientId: string; clientName: string; receivedOn: string; subject: string; details: string | null; status: string; handlerUserId: string | null; outcomeNote: string | null; daysOpen: number }

const todayIso = () => new Date().toISOString().slice(0, 10)

export default function ComplaintsTab() {
  const canWrite = usePermissions(["INSURANCEBROKERAGE_MANAGE", "INSURANCEBROKERAGE_ADMIN"])
  const qc = useQueryClient()
  const [status, setStatus] = useState(""), [editing, setEditing] = useState<C | "new" | null>(null), [resolving, setResolving] = useState<C | null>(null), [handlerFor, setHandlerFor] = useState<C | null>(null)
  const { data, isLoading, isError } = useQuery({ queryKey: ["ib-complaints", status], queryFn: async () => (await apiClient.get(`${BASE}/complaints`, { params: status ? { status } : {} })).data as C[] })
  const people = useQuery({ queryKey: ["ib-people"], enabled: canWrite, retry: false, queryFn: async (): Promise<Person[]> => {
    const rows = (await apiClient.get("/api/v1/identity/users")).data as { id: string; firstName?: string; lastName?: string; email?: string }[]
    return (Array.isArray(rows) ? rows : []).map(u => ({ id: u.id, name: `${u.firstName ?? ""} ${u.lastName ?? ""}`.trim() + (u.email ? ` · ${u.email}` : "") }))
  } })
  const refresh = () => qc.invalidateQueries({ queryKey: ["ib-complaints"] })
  const plain = useMutation({
    mutationFn: (v: { id: string; to: string }) => apiClient.post(`${BASE}/complaints/${v.id}/move`, { status: v.to, note: null }),
    onSuccess: refresh, onError: async e => toast.error(await errorText(e, "That did not work")),
  })
  const rows = data ?? []
  return (
    <div>
      <SectionTitle right={<>
        <select aria-label="Show" value={status} onChange={e => setStatus(e.target.value)}>
          <option value="">All</option>
          {STATUSES.map(([c, l]) => <option key={c} value={c}>{l}</option>)}
        </select>{" "}
        {canWrite && <Btn kind="primary" onClick={() => setEditing("new")}>Log a complaint</Btn>}
      </>}>Complaints</SectionTitle>
      <div style={{ ...muted, marginBottom: 8 }}>{isLoading || isError ? "" : registerLine(rows)} This register keeps what was received, who handles it and how it ended. It sets no response-time targets.</div>
      <div style={{ ...card, padding: 0, overflowX: "auto" }}>
        {isError ? <Empty>Could not load the complaints. Please try again.</Empty> : isLoading ? <Empty>Loading…</Empty> : rows.length === 0 ? <Empty>No complaints to show.</Empty> : (
          <table style={{ width: "100%", borderCollapse: "collapse" }}>
            <thead><tr><th style={th}>Client</th><th style={th}>Complaint</th><th style={th}>Received</th><th style={th}>Handler</th><th style={th}>Status</th><th /></tr></thead>
            <tbody>{rows.map(c => {
              const move = nextMove(c.status)
              return (
                <tr key={c.id}>
                  <td style={td}>{c.clientName}</td>
                  <td style={td}>{c.subject}{c.details && <div style={muted}>{c.details}</div>}{c.outcomeNote && <div style={muted}>Outcome: {c.outcomeNote}</div>}</td>
                  <td style={td}>{day(c.receivedOn)}<div style={muted}>{daysOpenText(c.daysOpen, c.status)}</div></td>
                  <td style={td}>{c.handlerUserId ? adviserLabel(c.handlerUserId, people.data ?? []) : "Not assigned"}</td>
                  <td style={td}><Pill tone={STATUS_TONE[c.status] ?? "neutral"}>{statusLabel(c.status)}</Pill></td>
                  <td style={{ ...td, textAlign: "right", whiteSpace: "nowrap" }}>{canWrite && <>
                    {c.status === "RECEIVED" && <><Btn small onClick={() => setEditing(c)}>Edit</Btn>{" "}</>}
                    {c.status !== "CLOSED" && <><Btn small onClick={() => setHandlerFor(c)}>Handler</Btn>{" "}</>}
                    {move && <Btn small disabled={plain.isPending} onClick={() => move.needsNote ? setResolving(c) : plain.mutate({ id: c.id, to: move.to })}>{move.label}</Btn>}</>}</td>
                </tr>)
            })}</tbody></table>)}
      </div>
      {editing && <ComplaintDialog c={editing === "new" ? null : editing} onClose={() => setEditing(null)} onSaved={refresh} />}
      {resolving && <ResolveDialog c={resolving} onClose={() => setResolving(null)} onSaved={refresh} />}
      {handlerFor && <HandlerDialog c={handlerFor} people={people.data ?? []} loadFailed={people.isError} onClose={() => setHandlerFor(null)} onSaved={refresh} />}
    </div>
  )
}

function ComplaintDialog({ c, onClose, onSaved }: { c: C | null; onClose: () => void; onSaved: () => void }) {
  const today = todayIso()
  const lookups = useLookups()
  const [f, setF] = useState<ComplaintForm>(c ? { clientId: c.clientId, receivedOn: c.receivedOn, subject: c.subject, details: c.details ?? "" } : { clientId: "", receivedOn: today, subject: "", details: "" })
  const [err, setErr] = useState("")
  const set = (k: keyof ComplaintForm) => (v: string) => setF({ ...f, [k]: v })
  const save = useMutation({
    mutationFn: () => c ? apiClient.put(`${BASE}/complaints/${c.id}`, complaintRequest(f)) : apiClient.post(`${BASE}/complaints`, complaintRequest(f)),
    onSuccess: () => { toast.success("Saved"); onSaved(); onClose() },
    onError: async x => setErr(await errorText(x, "Could not save")),
  })
  const problem = complaintProblem(f, today, !c)
  return (
    <Dialog title={c ? "Edit complaint" : "Log a complaint"} onClose={onClose} width={540}
      footer={<><Btn onClick={onClose}>Cancel</Btn><Btn kind="primary" disabled={!!problem || save.isPending} onClick={() => { setErr(""); save.mutate() }}>{save.isPending ? "Saving…" : "Save"}</Btn></>}>
      {!c && <Pick label="Client" value={f.clientId} onChange={set("clientId")} blank="Choose a client" options={lookups.clients.map(x => [x.id, x.clientName] as const)} />}
      <Input label="Date received" type="date" value={f.receivedOn} onChange={set("receivedOn")} />
      <Input label="What is it about?" value={f.subject} onChange={set("subject")} />
      <Input label="Details (optional)" value={f.details} onChange={set("details")} />
      <div style={muted}>Do not record identity numbers here. You will be the handler until you assign someone else.</div>
      {f.subject && problem && <ErrorLine text={problem} />}
      {err && <ErrorLine text={err} />}
    </Dialog>
  )
}

function ResolveDialog({ c, onClose, onSaved }: { c: C; onClose: () => void; onSaved: () => void }) {
  const [note, setNote] = useState(""), [err, setErr] = useState("")
  const save = useMutation({
    mutationFn: () => apiClient.post(`${BASE}/complaints/${c.id}/move`, { status: "RESOLVED", note: note.trim() }),
    onSuccess: () => { toast.success("Complaint resolved"); onSaved(); onClose() },
    onError: async x => setErr(await errorText(x, "Could not save")),
  })
  const problem = noteProblem(note)
  return (
    <Dialog title={`Resolve: ${c.subject}`} onClose={onClose} width={480}
      footer={<><Btn onClick={onClose}>Cancel</Btn><Btn kind="primary" disabled={!!problem || save.isPending} onClick={() => { setErr(""); save.mutate() }}>{save.isPending ? "Saving…" : "Resolve"}</Btn></>}>
      <Input label="How was it resolved?" value={note} onChange={setNote} autoFocus />
      <div style={muted}>Once closed, a complaint cannot be edited.</div>
      {note && problem && <ErrorLine text={problem} />}
      {err && <ErrorLine text={err} />}
    </Dialog>
  )
}

function HandlerDialog({ c, people, loadFailed, onClose, onSaved }: { c: C; people: Person[]; loadFailed: boolean; onClose: () => void; onSaved: () => void }) {
  const [who, setWho] = useState(c.handlerUserId ?? ""), [err, setErr] = useState("")
  const save = useMutation({
    mutationFn: () => apiClient.put(`${BASE}/complaints/${c.id}/handler`, { handlerUserId: who || null }),
    onSuccess: () => { toast.success("Handler saved"); onSaved(); onClose() },
    onError: async x => setErr(await errorText(x, "Could not save the handler")),
  })
  return (
    <Dialog title={`Handler: ${c.subject}`} onClose={onClose} width={480}
      footer={<><Btn onClick={onClose}>Cancel</Btn><Btn kind="primary" disabled={loadFailed || save.isPending} onClick={() => { setErr(""); save.mutate() }}>{save.isPending ? "Saving…" : "Save"}</Btn></>}>
      {loadFailed ? <div style={muted}>Could not load the people in your company. You may not have permission to see them.</div>
        : <Pick label="Who is handling this?" value={who} onChange={setWho} blank="Not assigned" options={people.map(p => [p.id, p.name] as const)} />}
      {err && <ErrorLine text={err} />}
    </Dialog>
  )
}
