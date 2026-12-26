// src/pages/agriculture/AgJobCardsTab.tsx
//
// Job cards of one farm: work given to a worker, with a checklist, hours and photos, handed in and approved by a supervisor.
// A worker (AGRICULTURE_TASK_EXECUTE) sees only the cards given to them; a supervisor (AGRICULTURE_TASK_MANAGE) sees every card of the
// farm. The server decides; the buttons only follow it (agJobCards.logic.ts). Hours here are a record of time, not wages.
import { useState } from "react"
import { Download, Plus, Upload } from "lucide-react"
import { useAuthStore } from "../../store/auth.store"
import { agConfirm } from "./agConfirm"
import { downloadFile } from "./agDownload"
import { jobApi, personLabel, useCardAction, useJobCard, useJobCards, usePeople, usePhotos } from "./agJobCards.api"
import {
  PRIORITIES, TASK_TYPES, hoursProblem, hoursText, jobActions, newCardProblem, progressText, reasonProblem, rightsOf, sortCards,
  statusLabel, typeLabel, JOB_STATUSES, type JobAction,
} from "./agJobCards.logic"
import { Empty, Warn } from "./agCropsUi"
import { Field, QueryError } from "./agUi"
import { btnDanger, btnGhost, btnPrimary, card, fmtDate, fmtDateTime, grid, inp, panel, statusBadge, td, theadStyle } from "./constants"

const today = () => new Date().toISOString().slice(0, 10)
const BADGE: Record<string, [string, string]> = {
  OPEN: ["var(--hf-surface-sunken)", "var(--hf-text-muted)"], ASSIGNED: ["var(--hf-info-soft)", "var(--hf-info-text)"],
  IN_PROGRESS: ["var(--hf-warning-soft)", "var(--hf-warning-text)"], SUBMITTED: ["var(--hf-violet-soft)", "var(--hf-violet-text)"],
  APPROVED: ["var(--hf-success-soft-strong)", "var(--hf-success-text-strong)"], CANCELLED: ["var(--hf-surface-sunken)", "var(--hf-text-muted)"],
}
const badge = (status: string) => {
  const [bg, fg] = BADGE[status] ?? ["var(--hf-surface-sunken)", "var(--hf-text-muted)"]
  return { ...statusBadge(""), background: bg, color: fg }
}

function NewCard({ farmId, onDone }: { farmId: string; onDone: () => void }) {
  const people = usePeople(true)
  const [f, setF] = useState({ title: "", instructions: "", taskType: "GENERAL", priority: "NORMAL", dueDate: "", assignedTo: "", steps: "" })
  const problem = newCardProblem(f)
  const create = useCardAction(farmId, null, () => jobApi.create(farmId, {
    title: f.title.trim(), instructions: f.instructions.trim() || undefined, taskType: f.taskType, priority: f.priority,
    dueDate: f.dueDate || undefined, assignedTo: f.assignedTo || undefined,
    checklist: f.steps.split("\n").map(s => s.trim()).filter(Boolean),
  }))
  return (
    <div style={panel}>
      <div style={grid}>
        <Field label="Title *"><input style={inp} value={f.title} maxLength={200} onChange={e => setF({ ...f, title: e.target.value })} /></Field>
        <Field label="Type"><select style={inp} value={f.taskType} onChange={e => setF({ ...f, taskType: e.target.value })}>{TASK_TYPES.map(t => <option key={t} value={t}>{typeLabel(t)}</option>)}</select></Field>
        <Field label="Priority"><select style={inp} value={f.priority} onChange={e => setF({ ...f, priority: e.target.value })}>{PRIORITIES.map(t => <option key={t} value={t}>{typeLabel(t)}</option>)}</select></Field>
        <Field label="Due date"><input type="date" style={inp} value={f.dueDate} onChange={e => setF({ ...f, dueDate: e.target.value })} /></Field>
        <Field label="Give to" hint={people.isError ? "Could not load people. Save it now and give it out later." : undefined}>
          <select style={inp} value={f.assignedTo} onChange={e => setF({ ...f, assignedTo: e.target.value })}>
            <option value="">Not yet</option>{(people.data ?? []).map(p => <option key={p.id} value={p.id}>{personLabel(p)}</option>)}
          </select>
        </Field>
      </div>
      <div style={{ marginTop: 10 }}><Field label="What needs doing"><textarea style={{ ...inp, minHeight: 60, resize: "vertical" }} value={f.instructions} onChange={e => setF({ ...f, instructions: e.target.value })} /></Field></div>
      <div style={{ marginTop: 10 }}><Field label="Checklist (one step per line)"><textarea style={{ ...inp, minHeight: 60, resize: "vertical" }} value={f.steps} onChange={e => setF({ ...f, steps: e.target.value })} /></Field></div>
      {problem && f.title !== "" && <Warn tone="danger">{problem}</Warn>}
      <div style={{ display: "flex", gap: 8, marginTop: 12 }}>
        <button type="button" style={{ ...btnPrimary, opacity: !problem && !create.isPending ? 1 : 0.5 }} disabled={!!problem || create.isPending}
          onClick={() => create.mutate(undefined, { onSuccess: onDone })}>{create.isPending ? "Saving…" : "Create job card"}</button>
        <button type="button" style={btnGhost} onClick={onDone}>Cancel</button>
      </div>
    </div>
  )
}

function Photos({ id, canAdd }: { id: string; canAdd: boolean }) {
  const photos = usePhotos(id)
  const [file, setFile] = useState<File | null>(null)
  const upload = useCardAction("", id, () => jobApi.addPhoto(id, file!))
  return (
    <div>
      <h4 style={{ fontSize: 12.5, margin: "14px 0 6px" }}>Photos</h4>
      {photos.isError && <QueryError onRetry={() => void photos.refetch()} what="the photos" />}
      {(photos.data ?? []).length === 0 && !photos.isError && <p style={{ fontSize: 12, color: "var(--hf-text-faint)", margin: 0 }}>No photos yet.</p>}
      {(photos.data ?? []).map(p => (
        <div key={p.id} style={{ display: "flex", alignItems: "center", gap: 8, fontSize: 12.5, padding: "3px 0" }}>
          <span>{p.fileName}</span><span style={{ color: "var(--hf-text-faint)" }}>{fmtDateTime(p.uploadedAt)}{p.uploadedByName ? ` · ${p.uploadedByName}` : ""}</span>
          <button type="button" style={{ ...btnGhost, padding: "2px 8px" }} aria-label={`Download ${p.fileName}`}
            onClick={() => void downloadFile(`/api/v1/agriculture/job-cards/evidence/${p.id}/download`, {}, p.fileName)}><Download size={12} /></button>
        </div>
      ))}
      {canAdd && (
        <div style={{ display: "flex", gap: 8, alignItems: "center", marginTop: 8 }}>
          <input type="file" accept="image/*" aria-label="Photo to add" onChange={e => setFile(e.target.files?.[0] ?? null)} style={{ fontSize: 12 }} />
          <button type="button" style={{ ...btnGhost, opacity: file ? 1 : 0.5 }} disabled={!file || upload.isPending}
            onClick={() => upload.mutate(undefined, { onSuccess: () => { setFile(null); void photos.refetch() } })}><Upload size={12} /> Add photo</button>
        </div>
      )}
    </div>
  )
}

function Detail({ farmId, id, canWorkAs, onClose }: { farmId: string; id: string; canWorkAs: { manage: boolean; execute: boolean; userId: string | null }; onClose: () => void }) {
  const { data: c, isLoading, isError, refetch } = useJobCard(id)
  const people = usePeople(canWorkAs.manage)
  const [note, setNote] = useState("")
  const [reason, setReason] = useState("")
  const [asking, setAsking] = useState<"" | "sendBack" | "cancel">("")
  const [step, setStep] = useState("")
  const [assignTo, setAssignTo] = useState("")
  const [hrs, setHrs] = useState({ date: today(), hours: "", note: "" })
  const useAct = (run: () => Promise<unknown>) => useCardAction(farmId, id, run)
  const start = useAct(() => jobApi.start(id)), submit = useAct(() => jobApi.submit(id, note)), approve = useAct(() => jobApi.approve(id))
  const sendBack = useAct(() => jobApi.sendBack(id, reason.trim())), cancel = useAct(() => jobApi.cancel(id, reason.trim()))
  const addStep = useAct(() => jobApi.addStep(id, step.trim())), assign = useAct(() => jobApi.assign(id, assignTo))
  const addHours = useAct(() => jobApi.addHours(id, { workDate: hrs.date, hours: Number(hrs.hours), note: hrs.note.trim() || undefined }))
  const removeHours = useCardAction<string>(farmId, id, t => jobApi.removeHours(id, t))
  const tick = useCardAction<{ item: string; done: boolean }>(farmId, id, v => jobApi.tick(id, v.item, v.done))

  if (isLoading) return <p style={{ fontSize: 13, color: "var(--hf-text-faint)" }}>Loading…</p>
  if (isError || !c) return <QueryError onRetry={() => void refetch()} what="this job card" onBack={onClose} />
  const can = new Set<JobAction>(jobActions(c, { manage: canWorkAs.manage, execute: canWorkAs.execute }, canWorkAs.userId))
  const hProblem = hoursProblem(hrs.hours, hrs.date, today())
  const rProblem = reasonProblem(reason)
  const done = () => { setAsking(""); setReason("") }

  return (
    <div style={{ ...card, marginTop: 14 }}>
      <div style={{ display: "flex", justifyContent: "space-between", gap: 10, flexWrap: "wrap" }}>
        <div>
          <h3 style={{ fontSize: 15, margin: 0 }}>{c.title}</h3>
          <p style={{ fontSize: 12, color: "var(--hf-text-muted)", margin: "3px 0 0" }}>
            {typeLabel(c.taskType)} · {typeLabel(c.priority)} priority · due {fmtDate(c.dueDate)}{c.overdue ? " (overdue)" : ""} · {c.assignedToName ? `given to ${c.assignedToName}` : "not given out yet"}
          </p>
        </div>
        <div style={{ display: "flex", gap: 8, alignItems: "flex-start" }}><span style={badge(c.status)}>{statusLabel(c.status)}</span><button type="button" style={btnGhost} onClick={onClose}>Close</button></div>
      </div>
      {c.instructions && <p style={{ fontSize: 13, whiteSpace: "pre-wrap", margin: "10px 0 0" }}>{c.instructions}</p>}
      {c.returnReason && c.status === "IN_PROGRESS" && <Warn>Sent back: {c.returnReason}</Warn>}
      {c.status === "CANCELLED" && c.cancelReason && <Warn>Cancelled: {c.cancelReason}</Warn>}
      {c.completionNote && <p style={{ fontSize: 12.5, margin: "10px 0 0" }}><strong>Worker's note:</strong> {c.completionNote}</p>}
      {c.status === "APPROVED" && <p style={{ fontSize: 12.5, margin: "10px 0 0" }}>Approved{c.approvedByName ? ` by ${c.approvedByName}` : ""} {fmtDateTime(c.approvedAt)}. This card is locked.</p>}

      <h4 style={{ fontSize: 12.5, margin: "14px 0 6px" }}>Checklist · {progressText(c)}</h4>
      {c.items.length === 0 && <p style={{ fontSize: 12, color: "var(--hf-text-faint)", margin: 0 }}>No steps.</p>}
      {c.items.map(i => (
        <label key={i.id} style={{ display: "flex", gap: 8, alignItems: "center", fontSize: 13, padding: "2px 0" }}>
          <input type="checkbox" checked={i.done} disabled={!can.has("tick") || tick.isPending} onChange={e => tick.mutate({ item: i.id, done: e.target.checked })} />
          <span style={{ textDecoration: i.done ? "line-through" : undefined }}>{i.text}</span>
          {i.done && i.doneByName && <span style={{ fontSize: 11, color: "var(--hf-text-faint)" }}>{i.doneByName}</span>}
        </label>
      ))}
      {can.has("addStep") && (
        <div style={{ display: "flex", gap: 8, marginTop: 6 }}>
          <input style={inp} aria-label="New step" placeholder="Add a step" maxLength={300} value={step} onChange={e => setStep(e.target.value)} />
          <button type="button" style={{ ...btnGhost, opacity: step.trim() ? 1 : 0.5 }} disabled={!step.trim() || addStep.isPending} onClick={() => addStep.mutate(undefined, { onSuccess: () => setStep("") })}><Plus size={12} /> Add</button>
        </div>
      )}

      <h4 style={{ fontSize: 12.5, margin: "14px 0 6px" }}>Hours · {hoursText(c.hoursTotal)}</h4>
      {c.time.length === 0 && <p style={{ fontSize: 12, color: "var(--hf-text-faint)", margin: 0 }}>No hours recorded. These are a record of time worked, not wages.</p>}
      {c.time.map(t => (
        <div key={t.id} style={{ display: "flex", gap: 10, alignItems: "center", fontSize: 12.5, padding: "2px 0" }}>
          <span>{fmtDate(t.workDate)}</span><span>{hoursText(t.hours)}</span><span style={{ color: "var(--hf-text-muted)" }}>{t.workerName ?? ""}{t.note ? ` · ${t.note}` : ""}</span>
          {can.has("addHours") && (canWorkAs.manage || t.workerId === canWorkAs.userId) && (
            <button type="button" style={{ ...btnGhost, padding: "1px 8px" }} aria-label={`Remove ${hoursText(t.hours)} on ${t.workDate}`} onClick={() => removeHours.mutate(t.id)}>Remove</button>
          )}
        </div>
      ))}
      {can.has("addHours") && (
        <div style={{ ...grid, marginTop: 8, alignItems: "end" }}>
          <Field label="Day worked"><input type="date" style={inp} value={hrs.date} max={today()} onChange={e => setHrs({ ...hrs, date: e.target.value })} /></Field>
          <Field label="Hours" error={hrs.hours ? hProblem : null}><input style={inp} inputMode="decimal" value={hrs.hours} onChange={e => setHrs({ ...hrs, hours: e.target.value })} /></Field>
          <Field label="Note"><input style={inp} maxLength={500} value={hrs.note} onChange={e => setHrs({ ...hrs, note: e.target.value })} /></Field>
          <button type="button" style={{ ...btnGhost, opacity: hProblem || addHours.isPending ? 0.5 : 1 }} disabled={!!hProblem || addHours.isPending}
            onClick={() => addHours.mutate(undefined, { onSuccess: () => setHrs({ date: today(), hours: "", note: "" }) })}>Add hours</button>
        </div>
      )}

      <Photos id={id} canAdd={can.has("addPhoto")} />

      <div style={{ display: "flex", gap: 8, flexWrap: "wrap", marginTop: 16 }}>
        {can.has("start") && <button type="button" style={btnPrimary} disabled={start.isPending} onClick={() => start.mutate()}>Start</button>}
        {can.has("submit") && (
          <>
            <input style={{ ...inp, maxWidth: 280 }} aria-label="Note for the supervisor" placeholder="Note for the supervisor (optional)" maxLength={500} value={note} onChange={e => setNote(e.target.value)} />
            <button type="button" style={btnPrimary} disabled={submit.isPending}
              onClick={() => { void (async () => {
                if (c.itemsTotal > c.itemsDone && !(await agConfirm({ title: `Hand in with ${c.itemsTotal - c.itemsDone} step${c.itemsTotal - c.itemsDone === 1 ? "" : "s"} not ticked?`, confirmLabel: "Hand in" }))) return
                submit.mutate()
              })() }}>Hand in</button>
          </>
        )}
        {can.has("approve") && <button type="button" style={btnPrimary} disabled={approve.isPending} onClick={() => approve.mutate()}>Approve</button>}
        {can.has("sendBack") && <button type="button" style={btnGhost} onClick={() => setAsking("sendBack")}>Send back</button>}
        {can.has("cancel") && <button type="button" style={btnDanger} onClick={() => setAsking("cancel")}>Cancel card</button>}
      </div>
      {can.has("assign") && (
        <div style={{ display: "flex", gap: 8, marginTop: 10, alignItems: "end" }}>
          <Field label={c.assignedTo ? "Give to someone else" : "Give to"} hint={people.isError ? "Could not load people." : undefined}>
            <select style={{ ...inp, minWidth: 220 }} value={assignTo} onChange={e => setAssignTo(e.target.value)}><option value="">Choose…</option>{(people.data ?? []).map(p => <option key={p.id} value={p.id}>{personLabel(p)}</option>)}</select>
          </Field>
          <button type="button" style={{ ...btnGhost, opacity: assignTo ? 1 : 0.5 }} disabled={!assignTo || assign.isPending} onClick={() => assign.mutate(undefined, { onSuccess: () => setAssignTo("") })}>Give out</button>
        </div>
      )}
      {asking && (
        <div style={{ ...panel, marginTop: 12 }}>
          <Field label={asking === "sendBack" ? "Why is it being sent back? *" : "Why is it being cancelled? *"} error={reason ? rProblem : null}>
            <textarea style={{ ...inp, minHeight: 56 }} maxLength={500} value={reason} onChange={e => setReason(e.target.value)} />
          </Field>
          <div style={{ display: "flex", gap: 8, marginTop: 8 }}>
            <button type="button" style={asking === "cancel" ? btnDanger : btnPrimary} disabled={!!rProblem || sendBack.isPending || cancel.isPending}
              onClick={() => (asking === "sendBack" ? sendBack : cancel).mutate(undefined, { onSuccess: done })}>{asking === "sendBack" ? "Send back" : "Cancel the card"}</button>
            <button type="button" style={btnGhost} onClick={done}>Keep it</button>
          </div>
        </div>
      )}
    </div>
  )
}

export default function AgJobCardsTab({ farmId }: { farmId: string }) {
  const user = useAuthStore(s => s.user)
  const rights = rightsOf(user?.permissions)
  const userId = user?.userId ?? null
  const [status, setStatus] = useState("")
  const [mine, setMine] = useState(false)
  const [adding, setAdding] = useState(false)
  const [openId, setOpenId] = useState<string | null>(null)
  const { data, isLoading, isError, refetch } = useJobCards(farmId, status, mine)
  const cards = sortCards(data ?? [])
  const waiting = cards.filter(c => c.status === "SUBMITTED").length

  return (
    <div>
      <div style={{ display: "flex", gap: 10, alignItems: "center", flexWrap: "wrap", marginBottom: 12 }}>
        <label htmlFor="jc-status" style={{ fontSize: 12, fontWeight: 600 }}>Status</label>
        <select id="jc-status" style={{ ...inp, width: "auto" }} value={status} onChange={e => setStatus(e.target.value)}>
          <option value="">All</option>{JOB_STATUSES.map(s => <option key={s} value={s}>{statusLabel(s)}</option>)}
        </select>
        {rights.manage && <label style={{ fontSize: 12.5, display: "flex", gap: 6, alignItems: "center" }}><input type="checkbox" checked={mine} onChange={e => setMine(e.target.checked)} /> Only cards given to me</label>}
        {rights.manage && waiting > 0 && <span style={{ fontSize: 12.5, fontWeight: 600 }}>{waiting} waiting for approval</span>}
        <div style={{ flex: 1 }} />
        {rights.manage && !adding && <button type="button" style={btnPrimary} onClick={() => setAdding(true)}><Plus size={13} /> New job card</button>}
      </div>
      {adding && <NewCard farmId={farmId} onDone={() => setAdding(false)} />}
      {isLoading ? <p style={{ fontSize: 13, color: "var(--hf-text-faint)" }}>Loading…</p>
        : isError ? <QueryError onRetry={() => void refetch()} what="the job cards" />
        : cards.length === 0 ? <Empty>{rights.manage ? "No job cards yet. Create one to give work to someone." : "No job cards have been given to you."}</Empty>
        : (
          <table style={{ width: "100%", borderCollapse: "collapse", fontSize: 12.5 }}>
            <thead><tr style={theadStyle}>{["Job", "Type", "Due", "Status", "Given to", "Steps", "Hours"].map(h => <th key={h} style={{ ...td, textAlign: "left" }}>{h}</th>)}</tr></thead>
            <tbody>
              {cards.map(c => (
                <tr key={c.id} style={{ borderTop: "1px solid var(--hf-border-subtle)", background: c.id === openId ? "var(--hf-surface-muted)" : undefined }}>
                  <td style={td}><button type="button" onClick={() => setOpenId(c.id === openId ? null : c.id)} style={{ background: "none", border: "none", padding: 0, cursor: "pointer", color: "var(--hf-text)", fontWeight: 600, fontSize: 12.5, textAlign: "left" }}>{c.title}</button></td>
                  <td style={td}>{typeLabel(c.taskType)}</td>
                  <td style={td}>{fmtDate(c.dueDate)}{c.overdue ? " ⚠" : ""}</td>
                  <td style={td}><span style={badge(c.status)}>{statusLabel(c.status)}</span></td>
                  <td style={td}>{c.assignedToName ?? "—"}</td>
                  <td style={td}>{progressText(c)}</td>
                  <td style={td}>{hoursText(c.hoursTotal)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      {openId && <Detail key={openId} farmId={farmId} id={openId} canWorkAs={{ ...rights, userId }} onClose={() => setOpenId(null)} />}
    </div>
  )
}
