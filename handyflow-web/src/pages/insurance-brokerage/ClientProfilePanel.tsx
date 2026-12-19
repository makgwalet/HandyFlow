// A client's stage, segments and contact notes, and (for admins) the stage and segment names the company uses.
import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { errorText } from "../../api/projectDocs"
import { usePermissions } from "../../hooks/usePermission"
import { toast } from "../../store/toast.store"
import { Btn, Dialog, ErrorLine, Pill, day, muted } from "../projects/tabs/pmKit"
import { Input, Pick } from "../insurance/parts"
import { BASE } from "./lookups"
import { CHANNELS, LABEL_KINDS, channelLabel, followUpNote, noteProblem, noteRequest, openFollowUpsNote, type NoteForm } from "./profile.logic"

interface Label { id: string; kind: string; name: string }
interface Profile { stage: Label | null; segments: Label[]; openFollowUps: number }
interface Comm { id: string; occurredOn: string; channel: string; summary: string; followUpOn: string | null; followUpDone: boolean }

const todayIso = () => new Date().toISOString().slice(0, 10)

export function ClientProfilePanel({ clientId }: { clientId: string }) {
  const canWrite = usePermissions(["INSURANCEBROKERAGE_MANAGE", "INSURANCEBROKERAGE_ADMIN"])
  const qc = useQueryClient()
  const pKey = ["ib-profile", clientId], cKey = ["ib-comms", clientId]
  const profile = useQuery({ queryKey: pKey, queryFn: async () => (await apiClient.get(`${BASE}/clients/${clientId}/profile`)).data as Profile })
  const comms = useQuery({ queryKey: cKey, queryFn: async () => (await apiClient.get(`${BASE}/clients/${clientId}/communications`)).data as Comm[] })
  const labels = useQuery({ queryKey: ["ib-labels"], queryFn: async () => (await apiClient.get(`${BASE}/client-labels`)).data as Label[] })
  const refresh = () => { qc.invalidateQueries({ queryKey: pKey }); qc.invalidateQueries({ queryKey: cKey }) }
  const onError = async (e: unknown) => toast.error(await errorText(e, "That did not work"))
  const setStage = useMutation({ mutationFn: (labelId: string | null) => apiClient.put(`${BASE}/clients/${clientId}/stage`, { labelId }), onSuccess: refresh, onError })
  const addSeg = useMutation({ mutationFn: (labelId: string) => apiClient.post(`${BASE}/clients/${clientId}/segments`, { labelId }), onSuccess: refresh, onError })
  const delSeg = useMutation({ mutationFn: (labelId: string) => apiClient.delete(`${BASE}/clients/${clientId}/segments/${labelId}`), onSuccess: refresh, onError })
  const done = useMutation({ mutationFn: (id: string) => apiClient.post(`${BASE}/communications/${id}/follow-up-done`), onSuccess: refresh, onError })
  const [adding, setAdding] = useState(false)
  const p = profile.data
  const stages = (labels.data ?? []).filter(l => l.kind === "STAGE")
  const segs = (labels.data ?? []).filter(l => l.kind === "SEGMENT" && !(p?.segments ?? []).some(s => s.id === l.id))
  const today = todayIso()
  return (
    <>
      <div style={{ fontSize: 13, fontWeight: 700, margin: "16px 0 6px" }}>Stage and segments</div>
      {profile.isError ? <div style={muted}>Could not load this.</div> : !p ? <div style={muted}>Loading…</div> : (
        <div style={{ display: "flex", gap: 10, flexWrap: "wrap", alignItems: "center" }}>
          {canWrite ? (
            <select aria-label="Stage" value={p.stage?.id ?? ""} disabled={setStage.isPending} onChange={e => setStage.mutate(e.target.value || null)}>
              <option value="">No stage</option>
              {p.stage && !stages.some(s => s.id === p.stage!.id) && <option value={p.stage.id}>{p.stage.name}</option>}
              {stages.map(s => <option key={s.id} value={s.id}>{s.name}</option>)}
            </select>
          ) : <span>{p.stage?.name ?? "No stage"}</span>}
          {p.segments.map(s => <Pill key={s.id} tone="info">{s.name}{canWrite && <button aria-label={`Remove ${s.name}`} style={{ border: 0, background: "none", cursor: "pointer" }} onClick={() => delSeg.mutate(s.id)}> ×</button>}</Pill>)}
          {canWrite && segs.length > 0 && (
            <select aria-label="Add a segment" value="" onChange={e => e.target.value && addSeg.mutate(e.target.value)}>
              <option value="">Add a segment…</option>
              {segs.map(s => <option key={s.id} value={s.id}>{s.name}</option>)}
            </select>)}
        </div>)}
      {labels.data && labels.data.length === 0 && <div style={muted}>No stages or segments are set up yet. An admin can add them under "Stages and segments" on the Clients tab.</div>}

      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", margin: "16px 0 6px" }}>
        <div style={{ fontSize: 13, fontWeight: 700 }}>Contact notes {p && p.openFollowUps > 0 && <Pill tone="warning">{openFollowUpsNote(p.openFollowUps)}</Pill>}</div>
        {canWrite && <Btn small onClick={() => setAdding(true)}>Add a note</Btn>}
      </div>
      {comms.isError ? <div style={muted}>Could not load the notes.</div> : !comms.data ? <div style={muted}>Loading…</div> : comms.data.length === 0 ? <div style={muted}>No notes yet.</div> : (
        comms.data.map(c => {
          const f = followUpNote(c.followUpOn, c.followUpDone, today)
          return (
            <div key={c.id} style={{ padding: "6px 0", borderBottom: "1px solid var(--border, #e5e7eb)", fontSize: 13 }}>
              <div><strong>{day(c.occurredOn)}</strong> · {channelLabel(c.channel)}</div>
              <div style={{ whiteSpace: "pre-wrap" }}>{c.summary}</div>
              {f && <div style={{ marginTop: 3 }}><Pill tone={f.tone}>{f.text}</Pill>{canWrite && !c.followUpDone && <>{" "}<Btn small disabled={done.isPending} onClick={() => done.mutate(c.id)}>Mark done</Btn></>}</div>}
            </div>)
        }))}
      {adding && <NoteDialog clientId={clientId} onClose={() => setAdding(false)} onSaved={refresh} />}
    </>
  )
}

function NoteDialog({ clientId, onClose, onSaved }: { clientId: string; onClose: () => void; onSaved: () => void }) {
  const today = todayIso()
  const [f, setF] = useState<NoteForm>({ occurredOn: today, channel: "CALL", summary: "", followUpOn: "" })
  const [err, setErr] = useState("")
  const save = useMutation({
    mutationFn: () => apiClient.post(`${BASE}/clients/${clientId}/communications`, noteRequest(f)),
    onSuccess: () => { toast.success("Note added"); onSaved(); onClose() },
    onError: async e => setErr(await errorText(e, "Could not add the note")),
  })
  const problem = noteProblem(f, today)
  return (
    <Dialog title="Add a contact note" onClose={onClose} width={520}
      footer={<><Btn onClick={onClose}>Cancel</Btn><Btn kind="primary" disabled={!!problem || save.isPending} onClick={() => { setErr(""); save.mutate() }}>{save.isPending ? "Saving…" : "Save"}</Btn></>}>
      <Input label="Date of the contact" type="date" value={f.occurredOn} onChange={v => setF({ ...f, occurredOn: v })} />
      <Pick label="How" value={f.channel} onChange={v => setF({ ...f, channel: v })} options={CHANNELS} />
      <Field2 label="What was discussed" value={f.summary} onChange={v => setF({ ...f, summary: v })} />
      <Input label="Follow up on (optional)" type="date" value={f.followUpOn} onChange={v => setF({ ...f, followUpOn: v })} />
      <div style={muted}>Keep it short. Do not record identity numbers here. A note is kept as written and cannot be edited.</div>
      {f.summary && problem && <ErrorLine text={problem} />}
      {err && <ErrorLine text={err} />}
    </Dialog>
  )
}

function Field2({ label, value, onChange }: { label: string; value: string; onChange: (v: string) => void }) {
  return (
    <label style={{ display: "block", fontSize: 13, margin: "8px 0" }}>{label}
      <textarea value={value} rows={4} maxLength={1000} onChange={e => onChange(e.target.value)} style={{ display: "block", width: "100%", boxSizing: "border-box" }} />
    </label>
  )
}

/** Admins list the stage and segment names the company uses. Nothing is pre-filled. */
export function LabelSetup({ onClose }: { onClose: () => void }) {
  const qc = useQueryClient()
  const { data, isError } = useQuery({ queryKey: ["ib-labels"], queryFn: async () => (await apiClient.get(`${BASE}/client-labels`)).data as Label[] })
  const [kind, setKind] = useState("STAGE"), [name, setName] = useState(""), [err, setErr] = useState("")
  const refresh = () => qc.invalidateQueries({ queryKey: ["ib-labels"] })
  const add = useMutation({
    mutationFn: () => apiClient.post(`${BASE}/client-labels`, { kind, name }),
    onSuccess: () => { setName(""); refresh() }, onError: async e => setErr(await errorText(e, "Could not add the name")),
  })
  const retire = useMutation({
    mutationFn: (id: string) => apiClient.post(`${BASE}/client-labels/${id}/retire`),
    onSuccess: refresh, onError: async e => toast.error(await errorText(e, "Could not retire that name")),
  })
  return (
    <Dialog title="Stages and segments" onClose={onClose} width={560} footer={<Btn onClick={onClose}>Close</Btn>}>
      <div style={{ ...muted, marginBottom: 10 }}>Name the stages a client moves through and the segments you group clients by. Nothing is filled in for you. Retiring a name stops it being offered; clients that carry it keep it.</div>
      {isError ? <div style={muted}>Could not load the list.</div> : LABEL_KINDS.map(([code, title]) => (
        <div key={code} style={{ marginBottom: 10 }}>
          <div style={{ fontSize: 13, fontWeight: 700 }}>{title}s</div>
          {(data ?? []).filter(l => l.kind === code).length === 0 ? <div style={muted}>None yet.</div> : (data ?? []).filter(l => l.kind === code).map(l => (
            <div key={l.id} style={{ display: "flex", justifyContent: "space-between", padding: "4px 0", fontSize: 13 }}>
              <span>{l.name}</span><Btn small disabled={retire.isPending} onClick={() => retire.mutate(l.id)}>Retire</Btn>
            </div>))}
        </div>))}
      <div style={{ borderTop: "1px solid var(--border, #e5e7eb)", paddingTop: 10 }}>
        <Pick label="Add a" value={kind} onChange={setKind} options={LABEL_KINDS} />
        <Input label="Name" value={name} onChange={setName} />
        <Btn kind="primary" disabled={!name.trim() || add.isPending} onClick={() => { setErr(""); add.mutate() }}>{add.isPending ? "Adding…" : "Add"}</Btn>
        {err && <ErrorLine text={err} />}
      </div>
    </Dialog>
  )
}
