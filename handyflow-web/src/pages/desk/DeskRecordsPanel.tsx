// Desk > Problems & changes: problem records, change requests and major incidents, linked to the tickets they explain.
import { useState } from 'react'
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query'
import { apiClient } from '../../api/client'
import { usePermission } from '../../hooks/usePermission'
import { useCompanyUsers } from './UserPicker'
import {
  RECORD_KINDS, recordKindLabel, recordStatusLabel, validateRecordDraft, transitionNeeds, linkedTicketsLabel, conflictsLabel,
  toLocalInput, fromLocalInput, type RecordDraft, type RecordKind,
} from './desk.logic'

interface Summary {
  id: string; kind: RecordKind; number: string; title: string; status: string; priority: string; severity: string | null
  ownerName: string | null; changeType: string | null; risk: string | null; plannedStart: string | null; plannedEnd: string | null
  approvalStatus: string; ticketCount: number; updatedAt: string
}
interface Detail {
  summary: Summary; description: string | null; rootCause: string | null; workaround: string | null; resolution: string | null; review: string | null
  implementationPlan: string | null; backoutPlan: string | null; testPlan: string | null; approverId: string | null; approverName: string | null
  approvalComment: string | null; outcomeNote: string | null
  tickets: { id: string; ticketNumber: string; subject: string; status: string }[]; hiddenTickets: number
  updates: { id: string; authorName: string; kind: string; body: string; createdAt: string }[]
  conflicts: string[]; allowedNext: string[]; canDecide: boolean; planEditable: boolean
}

const box: React.CSSProperties = { background: 'var(--hf-surface)', border: '1px solid var(--hf-border)', borderRadius: 12, padding: '14px 18px', marginBottom: 12 }
const inp: React.CSSProperties = { padding: '8px 10px', border: '1.5px solid var(--hf-border)', borderRadius: 8, fontSize: 13, background: 'var(--hf-surface)', width: '100%', boxSizing: 'border-box' }
const btn: React.CSSProperties = { padding: '8px 14px', borderRadius: 8, border: 'none', background: 'var(--hf-primary)', color: 'var(--hf-text-on-solid)', fontWeight: 600, fontSize: 13, cursor: 'pointer' }
const ghost: React.CSSProperties = { padding: '8px 14px', borderRadius: 8, border: '1.5px solid var(--hf-border)', background: 'var(--hf-surface)', fontSize: 13, cursor: 'pointer' }
const lab: React.CSSProperties = { fontSize: 11, fontWeight: 700, color: 'var(--hf-text-faint)', textTransform: 'uppercase', letterSpacing: '0.06em', marginBottom: 4, display: 'block' }

const fmt = (iso: string | null) => (iso ? new Date(iso).toLocaleString('en-ZA', { dateStyle: 'medium', timeStyle: 'short' }) : '—')
const unwrap = (r: any) => r.data?.data ?? r.data
const msg = (e: any, fallback: string) => e?.response?.data?.message ?? fallback

const blank = (kind: RecordKind): RecordDraft => ({ kind, title: '', severity: '', changeType: 'NORMAL', risk: 'MEDIUM',
  plannedStart: '', plannedEnd: '', approverId: '', implementationPlan: '', backoutPlan: '', testPlan: '' })

export function DeskRecordsPanel() {
  const qc = useQueryClient()
  const mayManage = usePermission('DESK_MANAGE')
  const [kind, setKind] = useState<RecordKind>('PROBLEM')
  const [openId, setOpenId] = useState<string | null>(null)
  const [draft, setDraft] = useState<RecordDraft | null>(null)
  const [description, setDescription] = useState('')
  const [err, setErr] = useState('')
  const users = useCompanyUsers()

  const { data: rows = [], error: listError } = useQuery<Summary[]>({
    queryKey: ['desk-records', kind],
    queryFn: async () => unwrap(await apiClient.get('/api/v1/desk/records', { params: { kind } })) ?? [],
  })
  const create = useMutation({
    mutationFn: async () => {
      const d = draft!
      return unwrap(await apiClient.post('/api/v1/desk/records', {
        kind: d.kind, title: d.title.trim(), description: description.trim() || null, severity: d.kind === 'MAJOR_INCIDENT' ? d.severity : null,
        priority: d.kind === 'MAJOR_INCIDENT' ? 'URGENT' : 'NORMAL',
        changeType: d.kind === 'CHANGE' ? d.changeType : null, risk: d.kind === 'CHANGE' ? d.risk : null,
        plannedStart: fromLocalInput(d.plannedStart), plannedEnd: fromLocalInput(d.plannedEnd), approverId: d.approverId || null,
        implementationPlan: d.implementationPlan.trim() || null, backoutPlan: d.backoutPlan.trim() || null, testPlan: d.testPlan.trim() || null,
      })) as Detail
    },
    onSuccess: (d) => { setDraft(null); setDescription(''); setErr(''); qc.invalidateQueries({ queryKey: ['desk-records'] }); setOpenId(d.summary.id) },
    onError: (e: any) => setErr(msg(e, 'Could not save.')),
  })
  const trySave = () => {
    if (!draft) return
    const p = validateRecordDraft(draft)
    if (p) { setErr(p); return }
    setErr(''); create.mutate()
  }

  if (openId) return <RecordDetail id={openId} onBack={() => { setOpenId(null); qc.invalidateQueries({ queryKey: ['desk-records'] }) }} />

  const one = recordKindLabel(kind)
  return (
    <div style={{ maxWidth: 980 }}>
      <div role="tablist" aria-label="Record type" style={{ display: 'flex', gap: 6, marginBottom: 14 }}>
        {RECORD_KINDS.map(k => (
          <button key={k.kind} role="tab" aria-selected={kind === k.kind}
            style={{ ...ghost, ...(kind === k.kind ? { background: 'var(--hf-primary)', color: 'var(--hf-text-on-solid)', border: '1.5px solid var(--hf-primary)' } : {}) }}
            onClick={() => { setKind(k.kind); setDraft(null); setErr('') }}>{k.tab}</button>
        ))}
      </div>
      <p style={{ fontSize: 13, color: 'var(--hf-text-muted)', marginTop: 0 }}>
        {kind === 'PROBLEM' && 'A problem is the underlying cause behind several tickets. Link the tickets, find the cause, and record the workaround and the fix.'}
        {kind === 'CHANGE' && 'A change is planned work that could affect service. Draft the plan, send it for approval, and record how it went.'}
        {kind === 'MAJOR_INCIDENT' && 'A major incident is a serious outage being handled right now. Declare it, link the affected tickets, keep the timeline, then review it.'}
      </p>
      {(listError as any)?.response?.status === 403 && (
        <div role="alert" style={{ ...box, color: 'var(--hf-danger-text)', fontSize: 13 }}>{msg(listError, 'Your plan does not include this.')}</div>
      )}
      {rows.map(r => (
        <button key={r.id} onClick={() => setOpenId(r.id)} style={{ ...box, width: '100%', textAlign: 'left', cursor: 'pointer', display: 'block' }}>
          <div style={{ display: 'flex', justifyContent: 'space-between', gap: 10, alignItems: 'center' }}>
            <div><strong>{r.number}</strong> · {r.title}</div>
            <span style={{ fontSize: 12, fontWeight: 700 }}>{recordStatusLabel(r.status)}</span>
          </div>
          <div style={{ fontSize: 12, color: 'var(--hf-text-muted)', marginTop: 4 }}>
            {r.severity ? `${r.severity} · ` : ''}{r.changeType ? `${recordStatusLabel(r.changeType)} change · ` : ''}
            {r.plannedStart ? `${fmt(r.plannedStart)} · ` : ''}{r.ownerName ? `${r.ownerName} · ` : ''}{linkedTicketsLabel(r.ticketCount, 0)}
          </div>
        </button>
      ))}
      {rows.length === 0 && !draft && <div style={{ ...box, fontSize: 13, color: 'var(--hf-text-muted)' }}>No {one}s yet.</div>}
      {mayManage && !draft && <button style={btn} onClick={() => { setErr(''); setDraft(blank(kind)) }}>{kind === 'MAJOR_INCIDENT' ? 'Declare a major incident' : `New ${one}`}</button>}
      {draft && (
        <div style={box}>
          {err && <div role="alert" style={{ marginBottom: 10, color: 'var(--hf-danger-text)', fontSize: 13 }}>{err}</div>}
          <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 10 }}>
            <input aria-label="Title" style={{ ...inp, gridColumn: '1/-1' }} maxLength={200} placeholder="Title" value={draft.title} onChange={e => setDraft({ ...draft, title: e.target.value })} />
            <textarea aria-label="Description" style={{ ...inp, gridColumn: '1/-1', minHeight: 70 }} placeholder="What is happening? (optional)" value={description} onChange={e => setDescription(e.target.value)} />
            {kind === 'MAJOR_INCIDENT' && (
              <select aria-label="Severity" style={inp} value={draft.severity} onChange={e => setDraft({ ...draft, severity: e.target.value })}>
                <option value="">Severity...</option><option value="SEV1">SEV1 - everything down</option><option value="SEV2">SEV2 - major part down</option><option value="SEV3">SEV3 - degraded</option>
              </select>
            )}
            {kind === 'CHANGE' && (<>
              <select aria-label="Change type" style={inp} value={draft.changeType} onChange={e => setDraft({ ...draft, changeType: e.target.value })}>
                <option value="STANDARD">Standard (pre-approved, low risk)</option><option value="NORMAL">Normal</option><option value="EMERGENCY">Emergency</option>
              </select>
              <select aria-label="Risk" style={inp} value={draft.risk} onChange={e => setDraft({ ...draft, risk: e.target.value })}>
                <option value="LOW">Low risk</option><option value="MEDIUM">Medium risk</option><option value="HIGH">High risk</option>
              </select>
              <label style={{ fontSize: 12 }}>Planned start<input type="datetime-local" style={inp} value={draft.plannedStart} onChange={e => setDraft({ ...draft, plannedStart: e.target.value })} /></label>
              <label style={{ fontSize: 12 }}>Planned end<input type="datetime-local" style={inp} value={draft.plannedEnd} onChange={e => setDraft({ ...draft, plannedEnd: e.target.value })} /></label>
              <select aria-label="Approver" style={{ ...inp, gridColumn: '1/-1' }} value={draft.approverId} onChange={e => setDraft({ ...draft, approverId: e.target.value })}>
                <option value="">Approver (not needed for a standard change)</option>
                {users.map(u => <option key={u.id} value={u.id}>{u.firstName} {u.lastName}</option>)}
              </select>
              <textarea aria-label="Implementation plan" style={{ ...inp, gridColumn: '1/-1' }} placeholder="Implementation plan" value={draft.implementationPlan} onChange={e => setDraft({ ...draft, implementationPlan: e.target.value })} />
              <textarea aria-label="Back-out plan" style={{ ...inp, gridColumn: '1/-1' }} placeholder="Back-out plan: how to undo it" value={draft.backoutPlan} onChange={e => setDraft({ ...draft, backoutPlan: e.target.value })} />
              <textarea aria-label="Test plan" style={{ ...inp, gridColumn: '1/-1' }} placeholder="Test plan (needed for high risk)" value={draft.testPlan} onChange={e => setDraft({ ...draft, testPlan: e.target.value })} />
            </>)}
          </div>
          <div style={{ display: 'flex', gap: 8, marginTop: 12 }}>
            <button style={btn} disabled={create.isPending} onClick={trySave}>{create.isPending ? 'Saving...' : kind === 'MAJOR_INCIDENT' ? 'Declare' : 'Save'}</button>
            <button style={ghost} onClick={() => { setDraft(null); setErr('') }}>Cancel</button>
          </div>
        </div>
      )}
    </div>
  )
}

function RecordDetail({ id, onBack }: { id: string; onBack: () => void }) {
  const qc = useQueryClient()
  const mayManage = usePermission('DESK_MANAGE')
  const [err, setErr] = useState('')
  const [note, setNote] = useState('')
  const [ticketNo, setTicketNo] = useState('')
  const [comment, setComment] = useState('')
  const [fields, setFields] = useState<Record<string, string>>({})
  const { data: d, isLoading } = useQuery<Detail>({
    queryKey: ['desk-record', id],
    queryFn: async () => unwrap(await apiClient.get(`/api/v1/desk/records/${id}`)),
  })
  const refresh = (data: Detail) => { qc.setQueryData(['desk-record', id], data); qc.invalidateQueries({ queryKey: ['desk-records'] }); qc.invalidateQueries({ queryKey: ['desk-ticket-records'] }); setErr('') }
  const run = useMutation({
    mutationFn: async (f: () => Promise<any>) => unwrap(await f()) as Detail,
    onSuccess: refresh,
    onError: (e: any) => setErr(msg(e, 'That did not work.')),
  })
  if (isLoading || !d) return <div style={{ fontSize: 13, color: 'var(--hf-text-muted)' }}>Loading...</div>
  const s = d.summary
  const edit = (k: string, current: string | null) => fields[k] ?? current ?? ''
  const dirty = Object.keys(fields).length > 0
  const move = (to: string) => {
    const needs = transitionNeeds(s.kind, s.status, to)
    if (needs && !note.trim()) { setErr(needs + ' Write it in the note box first.'); return }
    run.mutate(() => apiClient.post(`/api/v1/desk/records/${id}/transition`, { status: to, note: note.trim() || null }))
    setNote('')
  }
  const textField = (key: string, label: string, current: string | null, show = true) => show && (
    <div style={{ marginBottom: 10 }}>
      <label style={lab} htmlFor={`f-${key}`}>{label}</label>
      <textarea id={`f-${key}`} style={{ ...inp, minHeight: 60 }} disabled={!mayManage} value={edit(key, current)} onChange={e => setFields({ ...fields, [key]: e.target.value })} />
    </div>
  )
  const planLocked = s.kind === 'CHANGE' && !d.planEditable
  const conflict = conflictsLabel(d.conflicts)

  return (
    <div style={{ maxWidth: 980 }}>
      <button style={{ ...ghost, marginBottom: 12 }} onClick={onBack}>Back</button>
      {err && <div role="alert" style={{ ...box, color: 'var(--hf-danger-text)', fontSize: 13 }}>{err}</div>}
      <div style={box}>
        <div style={{ display: 'flex', justifyContent: 'space-between', gap: 10 }}>
          <div><strong>{s.number}</strong> · {s.title}</div>
          <strong>{recordStatusLabel(s.status)}</strong>
        </div>
        <div style={{ fontSize: 12, color: 'var(--hf-text-muted)', marginTop: 4 }}>
          {s.severity ? `${s.severity} · ` : ''}{s.changeType ? `${recordStatusLabel(s.changeType)} change, ${s.risk?.toLowerCase()} risk · ` : ''}
          {s.plannedStart ? `${fmt(s.plannedStart)} to ${fmt(s.plannedEnd)} · ` : ''}{s.kind === 'CHANGE' ? `Approval: ${recordStatusLabel(s.approvalStatus)}${d.approverName ? ` (${d.approverName})` : ''}` : ''}
        </div>
        {d.description && <p style={{ fontSize: 13 }}>{d.description}</p>}
        {d.approvalComment && <div style={{ fontSize: 12 }}>Approver said: {d.approvalComment}</div>}
        {conflict && <div role="alert" style={{ marginTop: 8, fontSize: 12, color: 'var(--hf-danger-text)', fontWeight: 600 }}>{conflict}</div>}
      </div>

      <div style={box}>
        {textField('rootCause', 'Root cause', d.rootCause, s.kind === 'PROBLEM')}
        {textField('workaround', 'Workaround', d.workaround, s.kind === 'PROBLEM')}
        {textField('resolution', s.kind === 'MAJOR_INCIDENT' ? 'How it was resolved' : 'Resolution', d.resolution, s.kind !== 'CHANGE')}
        {textField('review', 'Review: what happened and what changes', d.review, s.kind === 'MAJOR_INCIDENT')}
        {s.kind === 'CHANGE' && (<>
          {planLocked && <div style={{ fontSize: 12, color: 'var(--hf-text-muted)', marginBottom: 8 }}>The plan is locked while the change is {recordStatusLabel(s.status).toLowerCase()}.</div>}
          {(
            <>
              <div style={{ marginBottom: 10 }}><label style={lab} htmlFor="f-impl">Implementation plan</label>
                <textarea id="f-impl" style={{ ...inp, minHeight: 60 }} disabled={!mayManage || planLocked} value={edit('implementationPlan', d.implementationPlan)} onChange={e => setFields({ ...fields, implementationPlan: e.target.value })} /></div>
              <div style={{ marginBottom: 10 }}><label style={lab} htmlFor="f-back">Back-out plan</label>
                <textarea id="f-back" style={{ ...inp, minHeight: 60 }} disabled={!mayManage || planLocked} value={edit('backoutPlan', d.backoutPlan)} onChange={e => setFields({ ...fields, backoutPlan: e.target.value })} /></div>
              <div style={{ marginBottom: 10 }}><label style={lab} htmlFor="f-test">Test plan</label>
                <textarea id="f-test" style={{ ...inp, minHeight: 60 }} disabled={!mayManage || planLocked} value={edit('testPlan', d.testPlan)} onChange={e => setFields({ ...fields, testPlan: e.target.value })} /></div>
            </>
          )}
          {d.outcomeNote && <div style={{ fontSize: 13 }}>Outcome: {d.outcomeNote}</div>}
        </>)}
        {mayManage && dirty && (
          <button style={btn} disabled={run.isPending}
            onClick={() => { run.mutate(() => apiClient.put(`/api/v1/desk/records/${id}`, fields)); setFields({}) }}>Save changes</button>
        )}
      </div>

      {mayManage && (
        <div style={box}>
          <label style={lab} htmlFor="f-note">Note (shown on the timeline; needed for some moves)</label>
          <textarea id="f-note" style={{ ...inp, minHeight: 50 }} maxLength={2000} value={note} onChange={e => setNote(e.target.value)} />
          <div style={{ display: 'flex', gap: 8, marginTop: 10, flexWrap: 'wrap' }}>
            {d.allowedNext.map(to => (
              <button key={to} style={ghost} disabled={run.isPending} onClick={() => move(to)}>{s.kind === 'CHANGE' && to === 'SUBMITTED' ? 'Send for approval' : `Move to ${recordStatusLabel(to).toLowerCase()}`}</button>
            ))}
            <button style={ghost} disabled={!note.trim() || run.isPending}
              onClick={() => { run.mutate(() => apiClient.post(`/api/v1/desk/records/${id}/notes`, { body: note.trim() })); setNote('') }}>Add note only</button>
          </div>
          {d.canDecide && (
            <div style={{ marginTop: 14, paddingTop: 12, borderTop: '1px solid var(--hf-border-subtle)' }}>
              <strong style={{ fontSize: 13 }}>This change is waiting for your decision</strong>
              <input aria-label="Reason" style={{ ...inp, margin: '8px 0' }} maxLength={500} placeholder="Comment (needed to reject)" value={comment} onChange={e => setComment(e.target.value)} />
              <div style={{ display: 'flex', gap: 8 }}>
                <button style={btn} disabled={run.isPending} onClick={() => run.mutate(() => apiClient.post(`/api/v1/desk/records/${id}/decision`, { approve: true, comment: comment.trim() || null }))}>Approve</button>
                <button style={ghost} disabled={run.isPending} onClick={() => run.mutate(() => apiClient.post(`/api/v1/desk/records/${id}/decision`, { approve: false, comment: comment.trim() || null }))}>Reject</button>
              </div>
            </div>
          )}
        </div>
      )}

      <div style={box}>
        <strong style={{ fontSize: 13 }}>Linked tickets: {linkedTicketsLabel(d.tickets.length, d.hiddenTickets)}</strong>
        {d.tickets.map(t => (
          <div key={t.id} style={{ display: 'flex', justifyContent: 'space-between', fontSize: 13, padding: '6px 0', borderBottom: '1px solid var(--hf-border-subtle)' }}>
            <a href={`/desk/tickets/${t.id}`}>{t.ticketNumber}</a><span>{t.subject}</span><span>{recordStatusLabel(t.status)}</span>
            {mayManage && <button style={{ ...ghost, padding: '2px 8px' }} onClick={() => run.mutate(() => apiClient.delete(`/api/v1/desk/records/${id}/tickets/${t.id}`))}>Unlink</button>}
          </div>
        ))}
        {mayManage && (
          <div style={{ display: 'flex', gap: 8, marginTop: 10 }}>
            <input aria-label="Ticket number" style={inp} placeholder="Ticket number, e.g. HD-2026-000123" value={ticketNo} onChange={e => setTicketNo(e.target.value)} />
            <button style={btn} disabled={!ticketNo.trim() || run.isPending}
              onClick={() => { run.mutate(() => apiClient.post(`/api/v1/desk/records/${id}/tickets`, { ticketNumber: ticketNo.trim() })); setTicketNo('') }}>Link</button>
          </div>
        )}
        <div style={{ fontSize: 11, color: 'var(--hf-text-faint)', marginTop: 6 }}>Confidential tickets cannot be linked.</div>
      </div>

      <div style={box}>
        <strong style={{ fontSize: 13 }}>Timeline</strong>
        {[...d.updates].reverse().map(u => (
          <div key={u.id} style={{ fontSize: 13, padding: '6px 0', borderBottom: '1px solid var(--hf-border-subtle)' }}>
            <span style={{ color: 'var(--hf-text-faint)', fontSize: 11 }}>{fmt(u.createdAt)} · {u.authorName}</span>
            <div style={{ fontStyle: u.kind === 'NOTE' ? 'normal' : 'italic' }}>{u.body}</div>
          </div>
        ))}
      </div>
    </div>
  )
}

/** On a ticket: the problems, changes and major incidents it belongs to. */
export function TicketRecords({ ticketId }: { ticketId: string }) {
  const { data = [] } = useQuery<{ id: string; kind: string; number: string; title: string; status: string }[]>({
    queryKey: ['desk-ticket-records', ticketId],
    queryFn: async () => unwrap(await apiClient.get(`/api/v1/desk/tickets/${ticketId}/records`)) ?? [],
    retry: false,
  })
  if (data.length === 0) return null
  return (
    <div style={{ marginTop: 16 }}>
      <div style={{ fontSize: 10, fontWeight: 700, color: 'var(--hf-text-faint)', marginBottom: 6, textTransform: 'uppercase', letterSpacing: '0.06em' }}>Linked records</div>
      {data.map(r => (
        <div key={r.id} style={{ fontSize: 12, padding: '4px 0', display: 'flex', justifyContent: 'space-between', gap: 8 }}>
          <span><strong>{r.number}</strong> {r.title}</span><span>{recordStatusLabel(r.status)}</span>
        </div>
      ))}
    </div>
  )
}
