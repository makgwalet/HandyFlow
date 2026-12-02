// Desk > Problems & changes: problem records, change requests and major incidents, linked to the tickets they explain.
import { useState } from 'react'
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query'
import { ArrowLeft, ClipboardList, Link2, Plus, ShieldAlert, Siren, Wrench } from 'lucide-react'
import { apiClient } from '../../api/client'
import { usePermission } from '../../hooks/usePermission'
import { toast, errorMessage } from '../../store/toast.store'
import Chip from '../../components/ui/Chip'
import { useCompanyUsers } from './UserPicker'
import { DButton, Field, Card, EmptyState, SkeletonRows, Intro, ConfirmDialog, StatusChip } from './deskUi'
import {
  RECORD_KINDS, recordKindLabel, recordStatusLabel, validateRecordDraft, transitionNeeds, linkedTicketsLabel, conflictsLabel,
  fromLocalInput, type RecordDraft, type RecordKind, updateText,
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

const fmt = (iso: string | null) => (iso ? new Date(iso).toLocaleString('en-ZA', { dateStyle: 'medium', timeStyle: 'short' }) : '—')
const unwrap = (r: any) => r.data?.data ?? r.data
const KIND_ICON = { PROBLEM: <ClipboardList size={20} />, CHANGE: <Wrench size={20} />, MAJOR_INCIDENT: <Siren size={20} /> }
const DESTRUCTIVE = new Set(['CANCELLED', 'FAILED'])

const blank = (kind: RecordKind): RecordDraft => ({ kind, title: '', severity: '', changeType: 'NORMAL', risk: 'MEDIUM',
  plannedStart: '', plannedEnd: '', approverId: '', implementationPlan: '', backoutPlan: '', testPlan: '' })

function Meta({ r }: { r: Summary }) {
  return (
    <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap', alignItems: 'center', marginTop: 8 }}>
      {r.severity && <Chip tone={r.severity === 'SEV1' ? 'bad' : r.severity === 'SEV2' ? 'warn' : 'info'}>{r.severity}</Chip>}
      {r.changeType && <Chip tone="accent">{recordStatusLabel(r.changeType)} change</Chip>}
      {r.risk && <Chip tone={r.risk === 'HIGH' ? 'bad' : r.risk === 'MEDIUM' ? 'warn' : 'ok'}>{recordStatusLabel(r.risk)} risk</Chip>}
      {r.kind === 'CHANGE' && r.approvalStatus !== 'NOT_REQUIRED' && <Chip tone={r.approvalStatus === 'APPROVED' ? 'ok' : r.approvalStatus === 'REJECTED' ? 'bad' : 'warn'}>Approval: {recordStatusLabel(r.approvalStatus).toLowerCase()}</Chip>}
      <span style={{ fontSize: 12, color: 'var(--hf-text-muted)' }}>
        {[r.plannedStart ? fmt(r.plannedStart) : '', r.ownerName ?? '', linkedTicketsLabel(r.ticketCount, 0)].filter(Boolean).join(' · ')}
      </span>
    </div>
  )
}

export function DeskRecordsPanel() {
  const qc = useQueryClient()
  const mayManage = usePermission('DESK_MANAGE')
  const [kind, setKind] = useState<RecordKind>('PROBLEM')
  const [openId, setOpenId] = useState<string | null>(null)
  const [draft, setDraft] = useState<RecordDraft | null>(null)
  const [description, setDescription] = useState('')
  const [err, setErr] = useState('')
  const users = useCompanyUsers()

  const { data: rows = [], isLoading, error: listError } = useQuery<Summary[]>({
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
    onSuccess: (d) => {
      toast.success(`${d.summary.number} created`)
      setDraft(null); setDescription(''); setErr(''); qc.invalidateQueries({ queryKey: ['desk-records'] }); setOpenId(d.summary.id)
    },
    onError: (e) => setErr(errorMessage(e, 'Could not save.')),
  })
  const trySave = () => {
    if (!draft) return
    const p = validateRecordDraft(draft)
    if (p) { setErr(p); return }
    setErr(''); create.mutate()
  }

  if (openId) return <RecordDetail id={openId} onBack={() => { setOpenId(null); qc.invalidateQueries({ queryKey: ['desk-records'] }) }} />

  const one = recordKindLabel(kind)
  const set = (patch: Partial<RecordDraft>) => setDraft(d => (d ? { ...d, ...patch } : d))
  const tierBlocked = (listError as any)?.response?.status === 403
  return (
    <div style={{ maxWidth: 980 }}>
      <div role="tablist" aria-label="Record type" className="hf-dk-tabs">
        {RECORD_KINDS.map(k => (
          <button key={k.kind} role="tab" aria-selected={kind === k.kind} className="hf-dk-tab"
            onClick={() => { setKind(k.kind); setDraft(null); setErr('') }}>{k.tab}</button>
        ))}
      </div>
      <Intro>
        {kind === 'PROBLEM' && 'A problem is the underlying cause behind several tickets. Link the tickets, find the cause, and record the workaround and the fix.'}
        {kind === 'CHANGE' && 'A change is planned work that could affect service. Draft the plan, send it for approval, and record how it went.'}
        {kind === 'MAJOR_INCIDENT' && 'A major incident is a serious outage being handled right now. Declare it, link the affected tickets, keep the timeline, then review it.'}
      </Intro>

      {tierBlocked && <EmptyState icon={<ShieldAlert size={20} />} title="Not part of your plan" text={errorMessage(listError, 'Your plan does not include this.')} />}
      {isLoading && <SkeletonRows />}
      {!isLoading && !tierBlocked && (
        <div className="hf-dk-stack">
          {rows.map(r => (
            <button key={r.id} className="hf-dk-row" onClick={() => setOpenId(r.id)}>
              <div style={{ display: 'flex', justifyContent: 'space-between', gap: 12, alignItems: 'center' }}>
                <div style={{ minWidth: 0 }}>
                  <div style={{ fontSize: 12, fontWeight: 700, color: 'var(--hf-text-muted)', whiteSpace: 'nowrap', fontVariantNumeric: 'tabular-nums' }}>{r.number}</div>
                  <strong style={{ fontSize: 14 }}>{r.title}</strong>
                </div>
                <StatusChip status={r.status} label={recordStatusLabel(r.status)} />
              </div>
              <Meta r={r} />
            </button>
          ))}
          {rows.length === 0 && !draft && (
            <EmptyState icon={KIND_ICON[kind]} title={`No ${one}s yet`}
              text={mayManage ? `When you create one it will appear here.` : 'Nothing has been recorded yet.'}
              action={mayManage ? <DButton variant="primary" onClick={() => { setErr(''); setDraft(blank(kind)) }}><Plus size={14} />{kind === 'MAJOR_INCIDENT' ? 'Declare a major incident' : `New ${one}`}</DButton> : undefined} />
          )}
          {mayManage && !draft && rows.length > 0 && (
            <div><DButton variant="primary" onClick={() => { setErr(''); setDraft(blank(kind)) }}><Plus size={14} />{kind === 'MAJOR_INCIDENT' ? 'Declare a major incident' : `New ${one}`}</DButton></div>
          )}
        </div>
      )}

      {draft && (
        <div style={{ marginTop: 14 }}>
          <Card title={kind === 'MAJOR_INCIDENT' ? 'Declare a major incident' : `New ${one}`}>
            {err && <div role="alert" style={{ marginBottom: 12, padding: '8px 12px', borderRadius: 8, background: 'var(--hf-danger-soft)', color: 'var(--hf-danger-text)', fontSize: 13 }}>{err}</div>}
            <div className="hf-dk-grid2">
              <Field label="Title" htmlFor="rec-title" wide><input id="rec-title" className="hf-dk-field" maxLength={200} value={draft.title} onChange={e => set({ title: e.target.value })} autoFocus /></Field>
              <Field label="What is happening? (optional)" htmlFor="rec-desc" wide><textarea id="rec-desc" className="hf-dk-field" value={description} onChange={e => setDescription(e.target.value)} /></Field>
              {kind === 'MAJOR_INCIDENT' && (
                <Field label="Severity" htmlFor="rec-sev">
                  <select id="rec-sev" className="hf-dk-field" value={draft.severity} onChange={e => set({ severity: e.target.value })}>
                    <option value="">Choose...</option><option value="SEV1">SEV1 - everything down</option><option value="SEV2">SEV2 - a major part down</option><option value="SEV3">SEV3 - degraded</option>
                  </select>
                </Field>
              )}
              {kind === 'CHANGE' && (<>
                <Field label="Change type" htmlFor="rec-type" hint="A standard change is pre-approved and must be low risk.">
                  <select id="rec-type" className="hf-dk-field" value={draft.changeType} onChange={e => set({ changeType: e.target.value })}>
                    <option value="STANDARD">Standard</option><option value="NORMAL">Normal</option><option value="EMERGENCY">Emergency</option>
                  </select>
                </Field>
                <Field label="Risk" htmlFor="rec-risk">
                  <select id="rec-risk" className="hf-dk-field" value={draft.risk} onChange={e => set({ risk: e.target.value })}>
                    <option value="LOW">Low</option><option value="MEDIUM">Medium</option><option value="HIGH">High</option>
                  </select>
                </Field>
                <Field label="Planned start" htmlFor="rec-start"><input id="rec-start" type="datetime-local" className="hf-dk-field" value={draft.plannedStart} onChange={e => set({ plannedStart: e.target.value })} /></Field>
                <Field label="Planned end" htmlFor="rec-end"><input id="rec-end" type="datetime-local" className="hf-dk-field" value={draft.plannedEnd} onChange={e => set({ plannedEnd: e.target.value })} /></Field>
                <Field label="Approver" htmlFor="rec-appr" wide hint="Not needed for a standard change. Pick someone who can manage Desk, or they will not be able to approve.">
                  <select id="rec-appr" className="hf-dk-field" value={draft.approverId} onChange={e => set({ approverId: e.target.value })}>
                    <option value="">No approver</option>{users.map(u => <option key={u.id} value={u.id}>{u.firstName} {u.lastName}</option>)}
                  </select>
                </Field>
                <Field label="Implementation plan" htmlFor="rec-impl" wide><textarea id="rec-impl" className="hf-dk-field" value={draft.implementationPlan} onChange={e => set({ implementationPlan: e.target.value })} /></Field>
                <Field label="Back-out plan" htmlFor="rec-back" wide hint="How to undo the change if it goes wrong."><textarea id="rec-back" className="hf-dk-field" value={draft.backoutPlan} onChange={e => set({ backoutPlan: e.target.value })} /></Field>
                <Field label="Test plan" htmlFor="rec-test" wide hint="Needed for high-risk changes."><textarea id="rec-test" className="hf-dk-field" value={draft.testPlan} onChange={e => set({ testPlan: e.target.value })} /></Field>
              </>)}
            </div>
            <div className="hf-dk-actions" style={{ marginTop: 16 }}>
              <DButton variant="primary" loading={create.isPending} onClick={trySave}>{kind === 'MAJOR_INCIDENT' ? 'Declare' : 'Save'}</DButton>
              <DButton variant="ghost" onClick={() => { setDraft(null); setErr('') }}>Cancel</DButton>
            </div>
          </Card>
        </div>
      )}
    </div>
  )
}

function RecordDetail({ id, onBack }: { id: string; onBack: () => void }) {
  const qc = useQueryClient()
  const mayManage = usePermission('DESK_MANAGE')
  const [note, setNote] = useState('')
  const [noteErr, setNoteErr] = useState('')
  const [ticketNo, setTicketNo] = useState('')
  const [comment, setComment] = useState('')
  const [fields, setFields] = useState<Record<string, string>>({})
  const [confirm, setConfirm] = useState<string | null>(null)
  const { data: d, isLoading, error } = useQuery<Detail>({
    queryKey: ['desk-record', id],
    queryFn: async () => unwrap(await apiClient.get(`/api/v1/desk/records/${id}`)),
  })
  const run = useMutation({
    mutationFn: async (v: { f: () => Promise<any>; ok?: string }) => ({ data: unwrap(await v.f()) as Detail, ok: v.ok }),
    onSuccess: ({ data, ok }) => {
      qc.setQueryData(['desk-record', id], data)
      qc.invalidateQueries({ queryKey: ['desk-records'] }); qc.invalidateQueries({ queryKey: ['desk-ticket-records'] })
      if (ok) toast.success(ok)
    },
    onError: (e) => toast.error(errorMessage(e, 'That did not work.')),
  })

  if (error) return <div><DButton variant="ghost" onClick={onBack}><ArrowLeft size={14} />Back</DButton><EmptyState title="Could not open this record" text={errorMessage(error)} /></div>
  if (isLoading || !d) return <SkeletonRows rows={4} height={90} />
  const s = d.summary
  const edit = (k: string, current: string | null) => fields[k] ?? current ?? ''
  const dirty = Object.keys(fields).length > 0
  const doMove = (to: string) => {
    run.mutate({ f: () => apiClient.post(`/api/v1/desk/records/${id}/transition`, { status: to, note: note.trim() || null }), ok: `Moved to ${recordStatusLabel(to).toLowerCase()}` })
    setNote(''); setNoteErr(''); setConfirm(null)
  }
  const move = (to: string) => {
    const needs = transitionNeeds(s.kind, s.status, to)
    if (needs && !note.trim()) { setNoteErr(needs + ' Write it here first.'); return }
    if (DESTRUCTIVE.has(to)) { setConfirm(to); return }
    doMove(to)
  }
  const area = (key: string, label: string, current: string | null, show = true, locked = false, hint?: string) => show && (
    <Field label={label} htmlFor={`f-${key}`} hint={hint}>
      <textarea id={`f-${key}`} className="hf-dk-field" disabled={!mayManage || locked} value={edit(key, current)} onChange={e => setFields({ ...fields, [key]: e.target.value })} />
    </Field>
  )
  const planLocked = s.kind === 'CHANGE' && !d.planEditable
  const conflict = conflictsLabel(d.conflicts)
  const forward = d.allowedNext.filter(t => !DESTRUCTIVE.has(t))
  const stop = d.allowedNext.filter(t => DESTRUCTIVE.has(t))

  return (
    <div style={{ maxWidth: 980 }} className="hf-dk-stack">
      <div><DButton variant="ghost" size="sm" onClick={onBack}><ArrowLeft size={14} />All {recordKindLabel(s.kind)}s</DButton></div>

      <Card>
        <div style={{ display: 'flex', justifyContent: 'space-between', gap: 12, alignItems: 'flex-start', flexWrap: 'wrap' }}>
          <div style={{ minWidth: 0 }}>
            <div style={{ fontSize: 12, fontWeight: 700, color: 'var(--hf-text-muted)' }}>{s.number}</div>
            <h2 style={{ fontSize: 18, fontWeight: 700, margin: '2px 0 0' }}>{s.title}</h2>
          </div>
          <StatusChip status={s.status} label={recordStatusLabel(s.status)} />
        </div>
        <Meta r={s} />
        {d.description && <p style={{ fontSize: 13, margin: '12px 0 0', lineHeight: 1.5, color: 'var(--hf-text-secondary)' }}>{d.description}</p>}
        {s.kind === 'CHANGE' && d.approverName && <div style={{ fontSize: 12, color: 'var(--hf-text-muted)', marginTop: 10 }}>Approver: {d.approverName}{d.approvalComment ? ` said "${d.approvalComment}"` : ''}</div>}
        {conflict && <div role="alert" style={{ marginTop: 12, padding: '8px 12px', borderRadius: 8, background: 'var(--hf-warning-soft)', color: 'var(--hf-warning-text)', fontSize: 13, fontWeight: 600 }}>{conflict}</div>}
      </Card>

      {mayManage && d.canDecide && (
        <Card title="Waiting for your decision">
          <Field label="Comment" htmlFor="dec-comment" hint="Needed if you reject.">
            <input id="dec-comment" className="hf-dk-field" maxLength={500} value={comment} onChange={e => setComment(e.target.value)} />
          </Field>
          <div className="hf-dk-actions" style={{ marginTop: 12 }}>
            <DButton variant="primary" loading={run.isPending} onClick={() => run.mutate({ f: () => apiClient.post(`/api/v1/desk/records/${id}/decision`, { approve: true, comment: comment.trim() || null }), ok: 'Change approved' })}>Approve</DButton>
            <DButton variant="danger" loading={run.isPending} onClick={() => run.mutate({ f: () => apiClient.post(`/api/v1/desk/records/${id}/decision`, { approve: false, comment: comment.trim() || null }), ok: 'Change rejected' })}>Reject</DButton>
          </div>
        </Card>
      )}

      <Card title="Details" action={mayManage && dirty ? (
        <div className="hf-dk-actions">
          <DButton size="sm" variant="ghost" onClick={() => setFields({})}>Discard</DButton>
          <DButton size="sm" variant="primary" loading={run.isPending}
            onClick={() => { run.mutate({ f: () => apiClient.put(`/api/v1/desk/records/${id}`, fields), ok: 'Saved' }); setFields({}) }}>Save changes</DButton>
        </div>) : undefined}>
        <div className="hf-dk-stack">
          {area('rootCause', 'Root cause', d.rootCause, s.kind === 'PROBLEM')}
          {area('workaround', 'Workaround', d.workaround, s.kind === 'PROBLEM', false, 'Needed before this can become a known error.')}
          {area('resolution', s.kind === 'MAJOR_INCIDENT' ? 'How it was resolved' : 'Resolution', d.resolution, s.kind !== 'CHANGE')}
          {area('review', 'Review: what happened and what changes', d.review, s.kind === 'MAJOR_INCIDENT', false, 'Needed before this can be closed.')}
          {s.kind === 'CHANGE' && (<>
            {planLocked && <div style={{ fontSize: 12, color: 'var(--hf-text-muted)' }}>The plan is locked while the change is {recordStatusLabel(s.status).toLowerCase()}.</div>}
            {area('implementationPlan', 'Implementation plan', d.implementationPlan, true, planLocked)}
            {area('backoutPlan', 'Back-out plan', d.backoutPlan, true, planLocked)}
            {area('testPlan', 'Test plan', d.testPlan, true, planLocked)}
            {d.outcomeNote && <div style={{ fontSize: 13 }}><strong>Outcome:</strong> {d.outcomeNote}</div>}
          </>)}
        </div>
      </Card>

      {mayManage && d.allowedNext.length > 0 && (
        <Card title="Move on">
          <Field label="Note (shown on the timeline)" htmlFor="f-note" hint={noteErr ? undefined : 'Some moves need a note, such as why a change failed or was cancelled.'}>
            <textarea id="f-note" className="hf-dk-field" maxLength={2000} style={{ minHeight: 56 }} value={note} aria-invalid={!!noteErr}
              onChange={e => { setNote(e.target.value); setNoteErr('') }} />
          </Field>
          {noteErr && <div role="alert" style={{ color: 'var(--hf-danger-text)', fontSize: 12, marginTop: 4 }}>{noteErr}</div>}
          <div className="hf-dk-actions" style={{ marginTop: 12 }}>
            {forward.map((to, i) => (
              <DButton key={to} variant={i === 0 ? 'primary' : 'secondary'} disabled={run.isPending} onClick={() => move(to)}>
                {s.kind === 'CHANGE' && to === 'SUBMITTED' ? 'Send for approval' : `Move to ${recordStatusLabel(to).toLowerCase()}`}
              </DButton>
            ))}
            {stop.map(to => <DButton key={to} variant="danger" disabled={run.isPending} onClick={() => move(to)}>Mark as {recordStatusLabel(to).toLowerCase()}</DButton>)}
            <DButton variant="ghost" disabled={!note.trim() || run.isPending}
              onClick={() => { run.mutate({ f: () => apiClient.post(`/api/v1/desk/records/${id}/notes`, { body: note.trim() }), ok: 'Note added' }); setNote('') }}>Add note only</DButton>
          </div>
        </Card>
      )}

      <Card title={`Linked tickets: ${linkedTicketsLabel(d.tickets.length, d.hiddenTickets)}`}>
        {d.tickets.length === 0 && <div style={{ fontSize: 13, color: 'var(--hf-text-muted)' }}>No tickets are linked yet.</div>}
        {d.tickets.length > 0 && (
          <div className="hf-dk-tablewrap">
            <table className="hf-dk-table"><tbody>
              {d.tickets.map(t => (
                <tr key={t.id}>
                  <td style={{ whiteSpace: 'nowrap' }}><a href={`/desk/tickets/${t.id}`} style={{ color: 'var(--hf-accent-text)', fontWeight: 600 }}>{t.ticketNumber}</a></td>
                  <td>{t.subject}</td>
                  <td><StatusChip status={t.status} label={recordStatusLabel(t.status)} /></td>
                  {mayManage && <td className="num"><DButton size="sm" variant="ghost" onClick={() => run.mutate({ f: () => apiClient.delete(`/api/v1/desk/records/${id}/tickets/${t.id}`), ok: 'Ticket unlinked' })}>Unlink</DButton></td>}
                </tr>
              ))}
            </tbody></table>
          </div>
        )}
        {mayManage && (
          <form className="hf-dk-actions" style={{ marginTop: 12 }} onSubmit={e => { e.preventDefault(); if (ticketNo.trim()) { run.mutate({ f: () => apiClient.post(`/api/v1/desk/records/${id}/tickets`, { ticketNumber: ticketNo.trim() }), ok: 'Ticket linked' }); setTicketNo('') } }}>
            <input aria-label="Ticket number" className="hf-dk-field" style={{ maxWidth: 280 }} placeholder="Ticket number, e.g. HD-2026-000123" value={ticketNo} onChange={e => setTicketNo(e.target.value)} />
            <DButton type="submit" variant="secondary" disabled={!ticketNo.trim() || run.isPending}><Link2 size={14} />Link ticket</DButton>
          </form>
        )}
        <div className="hf-dk-hint" style={{ marginTop: 8 }}>Confidential tickets cannot be linked.</div>
      </Card>

      <Card title="Timeline">
        <ol style={{ listStyle: 'none', margin: 0, padding: 0 }}>
          {[...d.updates].reverse().map(u => (
            <li key={u.id} style={{ display: 'grid', gridTemplateColumns: '14px 1fr', gap: 12, paddingBottom: 14 }}>
              <span aria-hidden style={{ width: 8, height: 8, borderRadius: '50%', marginTop: 6, background: u.kind === 'NOTE' ? 'var(--hf-primary)' : u.kind === 'STATUS' ? 'var(--hf-warning)' : 'var(--hf-border-strong)' }} />
              <div>
                <div style={{ fontSize: 11, color: 'var(--hf-text-faint)' }}>{fmt(u.createdAt)} · {u.authorName}</div>
                <div style={{ fontSize: 13, color: u.kind === 'NOTE' ? 'var(--hf-text)' : 'var(--hf-text-secondary)', lineHeight: 1.45, whiteSpace: 'pre-wrap' }}>{updateText(u.kind, u.body)}</div>
              </div>
            </li>
          ))}
        </ol>
      </Card>

      {confirm && (
        <ConfirmDialog title={`Mark this ${recordKindLabel(s.kind)} as ${recordStatusLabel(confirm).toLowerCase()}?`}
          message="This is final: it cannot be moved on afterwards. Your note is recorded on the timeline." confirmLabel={`Mark as ${recordStatusLabel(confirm).toLowerCase()}`}
          danger busy={run.isPending} onConfirm={() => doMove(confirm)} onCancel={() => setConfirm(null)} />
      )}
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
      <div className="hf-dk-section" style={{ marginBottom: 6 }}>Linked records</div>
      {data.map(r => (
        <div key={r.id} style={{ fontSize: 12, padding: '5px 0', display: 'flex', justifyContent: 'space-between', gap: 8, alignItems: 'center' }}>
          <span style={{ minWidth: 0 }}><strong>{r.number}</strong> {r.title}</span><StatusChip status={r.status} label={recordStatusLabel(r.status)} />
        </div>
      ))}
    </div>
  )
}
