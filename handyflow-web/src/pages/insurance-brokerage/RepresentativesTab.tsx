// The people who act for the brokerage and the training they log. A record only: nothing is checked against any regulator, no standard is named,
// there are no targets and no reminders are sent.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { errorText } from "../../api/projectDocs"
import { usePermissions } from "../../hooks/usePermission"
import { toast } from "../../store/toast.store"
import { Btn, Dialog, Empty, ErrorLine, Pill, SectionTitle, card, day, muted, th, td } from "../projects/tabs/pmKit"
import { Input, Pick } from "../insurance/parts"
import { BASE } from "./lookups"
import { type Person } from "./adviser.logic"
import { STATUSES, STATUS_TONE, endProblem, expiryText, hoursText, nextMoves, repProblem, repRequest, statusLabel, trainingProblem, trainingRequest, voidProblem, windowProblem, yearlyHoursProblem, type RepForm, type TrainingForm } from "./representatives.logic"

interface R { id: string; personName: string; userId: string | null; roleTitle: string; reference: string | null; startDate: string; endDate: string | null; status: string; hoursThisYear: number; expiryState: string }
interface T { id: string; activity: string; provider: string | null; completedOn: string; hours: number; status: string; voidReason: string | null }
interface Settings { expiryWindowDays: number; yearlyHoursNote: number | null }

const todayIso = () => new Date().toISOString().slice(0, 10)

export default function RepresentativesTab() {
  const canWrite = usePermissions(["INSURANCEBROKERAGE_MANAGE", "INSURANCEBROKERAGE_ADMIN"])
  const isAdmin = usePermissions(["INSURANCEBROKERAGE_ADMIN"])
  const qc = useQueryClient()
  const [status, setStatus] = useState(""), [editing, setEditing] = useState<R | "new" | null>(null), [ending, setEnding] = useState<R | null>(null)
  const [training, setTraining] = useState<R | null>(null), [setup, setSetup] = useState(false)
  const { data, isLoading, isError } = useQuery({ queryKey: ["ib-reps", status], queryFn: async () => (await apiClient.get(`${BASE}/representatives`, { params: status ? { status } : {} })).data as R[] })
  const settings = useQuery({ queryKey: ["ib-gov-settings"], queryFn: async () => (await apiClient.get(`${BASE}/governance-settings`)).data as Settings })
  const people = useQuery({ queryKey: ["ib-people"], enabled: canWrite, retry: false, queryFn: async (): Promise<Person[]> => {
    const rows = (await apiClient.get("/api/v1/identity/users")).data as { id: string; firstName?: string; lastName?: string; email?: string }[]
    return (Array.isArray(rows) ? rows : []).map(u => ({ id: u.id, name: `${u.firstName ?? ""} ${u.lastName ?? ""}`.trim() + (u.email ? ` · ${u.email}` : "") }))
  } })
  const refresh = () => qc.invalidateQueries({ queryKey: ["ib-reps"] })
  const plain = useMutation({
    mutationFn: (v: { id: string; to: string }) => apiClient.post(`${BASE}/representatives/${v.id}/move`, { status: v.to, endDate: null }),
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
        {isAdmin && <><Btn onClick={() => setSetup(true)}>Settings</Btn>{" "}</>}
        {canWrite && <Btn kind="primary" onClick={() => setEditing("new")}>Add a representative</Btn>}
      </>}>Representatives</SectionTitle>
      <div style={{ ...muted, marginBottom: 8 }}>A record of who acts for the brokerage and the training they log. The reference is whatever you type: nothing here is checked against any regulator, and no reminders are sent. End dates that have passed or are coming up are marked on the list.</div>
      <div style={{ ...card, padding: 0, overflowX: "auto" }}>
        {isError ? <Empty>Could not load the representatives. Please try again.</Empty> : isLoading ? <Empty>Loading…</Empty> : rows.length === 0 ? <Empty>No representatives to show.</Empty> : (
          <table style={{ width: "100%", borderCollapse: "collapse" }}>
            <thead><tr><th style={th}>Person</th><th style={th}>Role</th><th style={th}>Period</th><th style={th}>Training</th><th style={th}>Status</th><th /></tr></thead>
            <tbody>{rows.map(r => (
              <tr key={r.id}>
                <td style={td}>{r.personName}{r.reference && <div style={muted}>Ref {r.reference}</div>}</td>
                <td style={td}>{r.roleTitle}</td>
                <td style={td}>{day(r.startDate)}{r.endDate ? ` to ${day(r.endDate)}` : ""}{r.expiryState && <div><Pill tone={r.expiryState === "PASSED" ? "warning" : "info"}>{expiryText(r.expiryState, r.endDate)}</Pill></div>}</td>
                <td style={td}>{hoursText(r.hoursThisYear, settings.data?.yearlyHoursNote ?? null)}</td>
                <td style={td}><Pill tone={STATUS_TONE[r.status] ?? "neutral"}>{statusLabel(r.status)}</Pill></td>
                <td style={{ ...td, textAlign: "right", whiteSpace: "nowrap" }}>
                  <Btn small onClick={() => setTraining(r)}>Training</Btn>{" "}
                  {canWrite && r.status !== "ENDED" && <>
                    <Btn small onClick={() => setEditing(r)}>Edit</Btn>{" "}
                    {nextMoves(r.status).map(m => <span key={m.to}><Btn small disabled={plain.isPending} onClick={() => m.to === "ENDED" ? setEnding(r) : plain.mutate({ id: r.id, to: m.to })}>{m.label}</Btn>{" "}</span>)}</>}</td>
              </tr>))}</tbody></table>)}
      </div>
      {editing && <RepDialog r={editing === "new" ? null : editing} people={people.data ?? []} onClose={() => setEditing(null)} onSaved={refresh} />}
      {ending && <EndDialog r={ending} onClose={() => setEnding(null)} onSaved={refresh} />}
      {training && <TrainingDialog r={training} canWrite={canWrite} onClose={() => setTraining(null)} onSaved={refresh} />}
      {setup && <SettingsDialog s={settings.data} onClose={() => setSetup(false)} />}
    </div>
  )
}

function RepDialog({ r, people, onClose, onSaved }: { r: R | null; people: Person[]; onClose: () => void; onSaved: () => void }) {
  const [f, setF] = useState<RepForm>(r ? { personName: r.personName, userId: r.userId ?? "", roleTitle: r.roleTitle, reference: r.reference ?? "", startDate: r.startDate, endDate: r.endDate ?? "" }
    : { personName: "", userId: "", roleTitle: "", reference: "", startDate: "", endDate: "" })
  const [err, setErr] = useState("")
  const set = (k: keyof RepForm) => (v: string) => setF({ ...f, [k]: v })
  const save = useMutation({
    mutationFn: () => r ? apiClient.put(`${BASE}/representatives/${r.id}`, repRequest(f)) : apiClient.post(`${BASE}/representatives`, repRequest(f)),
    onSuccess: () => { toast.success("Saved"); onSaved(); onClose() }, onError: async x => setErr(await errorText(x, "Could not save")),
  })
  const problem = repProblem(f)
  return (
    <Dialog title={r ? "Edit representative" : "Add a representative"} onClose={onClose} width={540}
      footer={<><Btn onClick={onClose}>Cancel</Btn><Btn kind="primary" disabled={!!problem || save.isPending} onClick={() => { setErr(""); save.mutate() }}>{save.isPending ? "Saving…" : "Save"}</Btn></>}>
      <Input label="Name" value={f.personName} onChange={set("personName")} />
      <Pick label="Linked user (optional)" value={f.userId} onChange={set("userId")} blank="Not linked" options={people.map(p => [p.id, p.name] as const)} />
      <Input label="Role" value={f.roleTitle} onChange={set("roleTitle")} />
      <Input label="Licence or registration reference (optional)" value={f.reference} onChange={set("reference")} />
      <Input label="Start date" type="date" value={f.startDate} onChange={set("startDate")} />
      <Input label="End date (optional)" type="date" value={f.endDate} onChange={set("endDate")} />
      <div style={muted}>Whatever you type is kept as typed: nothing is checked. Do not record identity numbers here.</div>
      {f.personName && problem && <ErrorLine text={problem} />}
      {err && <ErrorLine text={err} />}
    </Dialog>
  )
}

function EndDialog({ r, onClose, onSaved }: { r: R; onClose: () => void; onSaved: () => void }) {
  const today = todayIso()
  const [endDate, setEndDate] = useState(today), [err, setErr] = useState("")
  const save = useMutation({
    mutationFn: () => apiClient.post(`${BASE}/representatives/${r.id}/move`, { status: "ENDED", endDate }),
    onSuccess: () => { toast.success("Saved"); onSaved(); onClose() }, onError: async x => setErr(await errorText(x, "Could not save")),
  })
  const problem = endProblem(endDate, r.startDate, today)
  return (
    <Dialog title={`End: ${r.personName}`} onClose={onClose} width={440}
      footer={<><Btn onClick={onClose}>Cancel</Btn><Btn kind="primary" disabled={!!problem || save.isPending} onClick={() => { setErr(""); save.mutate() }}>{save.isPending ? "Saving…" : "End"}</Btn></>}>
      <Input label="End date" type="date" value={endDate} onChange={setEndDate} />
      <div style={muted}>An ended representative cannot be edited or reinstated, and no more training can be added.</div>
      {problem && <ErrorLine text={problem} />}
      {err && <ErrorLine text={err} />}
    </Dialog>
  )
}

function TrainingDialog({ r, canWrite, onClose, onSaved }: { r: R; canWrite: boolean; onClose: () => void; onSaved: () => void }) {
  const today = todayIso(), qc = useQueryClient()
  const [f, setF] = useState<TrainingForm>({ activity: "", provider: "", completedOn: today, hours: "" }), [err, setErr] = useState(""), [voiding, setVoiding] = useState<T | null>(null), [reason, setReason] = useState("")
  const list = useQuery({ queryKey: ["ib-training", r.id], queryFn: async () => (await apiClient.get(`${BASE}/representatives/${r.id}/training`)).data as T[] })
  const refresh = () => { qc.invalidateQueries({ queryKey: ["ib-training", r.id] }); onSaved() }
  const add = useMutation({
    mutationFn: () => apiClient.post(`${BASE}/representatives/${r.id}/training`, trainingRequest(f)),
    onSuccess: () => { setF({ activity: "", provider: "", completedOn: today, hours: "" }); setErr(""); refresh() }, onError: async x => setErr(await errorText(x, "Could not save")),
  })
  const doVoid = useMutation({
    mutationFn: () => apiClient.post(`${BASE}/training/${voiding!.id}/void`, { reason: reason.trim() }),
    onSuccess: () => { setVoiding(null); setReason(""); setErr(""); refresh() }, onError: async x => setErr(await errorText(x, "Could not void")),
  })
  const problem = trainingProblem(f, today), vProblem = voidProblem(reason)
  return (
    <Dialog title={`Training: ${r.personName}`} onClose={onClose} width={620} footer={<Btn onClick={onClose}>Close</Btn>}>
      {list.isError ? <div style={muted}>Could not load the training.</div> : (list.data ?? []).length === 0 ? <div style={muted}>No training entries yet.</div> : (list.data ?? []).map(t => (
        <div key={t.id} style={{ display: "flex", justifyContent: "space-between", gap: 8, padding: "4px 0", fontSize: 13, opacity: t.status === "VOID" ? 0.6 : 1 }}>
          <span>{t.status === "VOID" ? <s>{t.activity}</s> : t.activity}<div style={muted}>{day(t.completedOn)}{t.provider ? ` · ${t.provider}` : ""} · {Number(t.hours).toFixed(2)} h{t.voidReason ? ` · Voided: ${t.voidReason}` : ""}</div></span>
          {canWrite && t.status === "RECORDED" && r.status !== "ENDED" && <Btn small onClick={() => { setVoiding(t); setReason("") }}>Void</Btn>}
        </div>))}
      {voiding && <div style={{ borderTop: "1px solid var(--border, #e5e7eb)", marginTop: 8, paddingTop: 8 }}>
        <Input label={`Why void "${voiding.activity}"?`} value={reason} onChange={setReason} autoFocus />
        <Btn kind="primary" disabled={!!vProblem || doVoid.isPending} onClick={() => { setErr(""); doVoid.mutate() }}>Void entry</Btn>{" "}<Btn onClick={() => setVoiding(null)}>Cancel</Btn>
        {reason && vProblem && <ErrorLine text={vProblem} />}
      </div>}
      {canWrite && r.status !== "ENDED" && <div style={{ borderTop: "1px solid var(--border, #e5e7eb)", marginTop: 8, paddingTop: 8 }}>
        <Input label="Activity" value={f.activity} onChange={v => setF({ ...f, activity: v })} />
        <Input label="Provider (optional)" value={f.provider} onChange={v => setF({ ...f, provider: v })} />
        <Input label="Date completed" type="date" value={f.completedOn} onChange={v => setF({ ...f, completedOn: v })} />
        <Input label="Hours" type="number" value={f.hours} onChange={v => setF({ ...f, hours: v })} />
        <Btn kind="primary" disabled={!!problem || add.isPending} onClick={() => { setErr(""); add.mutate() }}>{add.isPending ? "Adding…" : "Add training"}</Btn>
        <div style={muted}>An entry cannot be edited. If it is wrong, void it with a reason. Voided entries are left out of the hours.</div>
        {f.activity && problem && <ErrorLine text={problem} />}
      </div>}
      {err && <ErrorLine text={err} />}
    </Dialog>
  )
}

function SettingsDialog({ s, onClose }: { s: Settings | undefined; onClose: () => void }) {
  const qc = useQueryClient()
  const [days, setDays] = useState(String(s?.expiryWindowDays ?? 60)), [hours, setHours] = useState(s?.yearlyHoursNote == null ? "" : String(s.yearlyHoursNote)), [err, setErr] = useState("")
  const save = useMutation({
    mutationFn: () => apiClient.put(`${BASE}/governance-settings`, { expiryWindowDays: Number(days), yearlyHoursNote: hours.trim() === "" ? null : Number(hours) }),
    onSuccess: () => { toast.success("Saved"); qc.invalidateQueries({ queryKey: ["ib-gov-settings"] }); qc.invalidateQueries({ queryKey: ["ib-reps"] }); onClose() },
    onError: async x => setErr(await errorText(x, "Could not save")),
  })
  const problem = windowProblem(days) ?? yearlyHoursProblem(hours)
  return (
    <Dialog title="Representative settings" onClose={onClose} width={480}
      footer={<><Btn onClick={onClose}>Cancel</Btn><Btn kind="primary" disabled={!!problem || save.isPending} onClick={() => { setErr(""); save.mutate() }}>{save.isPending ? "Saving…" : "Save"}</Btn></>}>
      <Input label="Mark end dates as 'ends soon' this many days ahead" type="number" value={days} onChange={setDays} />
      <Input label="Yearly training hours to show as a note (optional)" type="number" value={hours} onChange={setHours} />
      <div style={muted}>The hours figure is only shown beside each person's total. It is a note, not a target, and nothing is marked as met or missed.</div>
      {problem && <ErrorLine text={problem} />}
      {err && <ErrorLine text={err} />}
    </Dialog>
  )
}
