// src/pages/projects/tabs/SafetyTab.tsx
// Health and safety register: incidents and near misses with corrective actions, and toolbox talks.
// Whether an incident must be reported to the authorities is the company's safety officer's call; the screen only suggests it.
import { useState } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { apiClient } from '../../../api/client'
import { usePermission } from '../../../hooks/usePermission'
import { toast } from '../../../store/toast.store'
import { useConfirm } from '../useConfirm'
import { Btn, Dialog, Empty, ErrorLine, Field, Pill, SectionTitle, Stat, card, day, downloadFile, fail, inp, muted, one, td, th } from './pmKit'
import { PermitsPanel } from './PermitsPanel'
import { downloadCsv } from '../../invoicing/csv'
import { incidentsCsv, talksCsv } from '../safetyExport'
import { INCIDENT_TYPES, involvesPerson, reportableSuggested, typeLabel } from '../safety'

interface Action { id: string; description: string; assignedToName: string | null; dueDate: string | null; doneOn: string | null }
interface Incident {
  id: string; label: string; incidentType: string; occurredOn: string; occurredTime: string | null; location: string | null; description: string
  injuredName: string | null; injuredCompany: string | null; immediateAction: string | null; daysLost: number; reportable: boolean; reportedOn: string | null
  reportReference: string | null; rootCause: string | null; status: 'OPEN' | 'INVESTIGATING' | 'CLOSED'; closedByName: string | null; actions: Action[]; openActions: number
}
interface Talk { id: string; talkDate: string; topic: string; presenter: string | null; attendees: string | null; attendeeCount: number; notes: string | null }
interface Overview {
  summary: { incidents: number; open: number; nearMisses: number; lostTime: number; totalDaysLost: number; reportableNotReported: number; daysSinceLostTime: number | null; talksLast30Days: number; openActions: number }
  incidents: Incident[]; talks: Talk[]
}
interface Form { id: string | null; incidentType: string; occurredOn: string; occurredTime: string; location: string; description: string; injuredName: string; injuredCompany: string
  immediateAction: string; daysLost: string; reportable: boolean; reportedOn: string; reportReference: string; rootCause: string }

const TONE = { OPEN: 'warning', INVESTIGATING: 'info', CLOSED: 'success' } as const
const blank = (): Form => ({ id: null, incidentType: 'NEAR_MISS', occurredOn: new Date().toISOString().slice(0, 10), occurredTime: '', location: '', description: '', injuredName: '',
  injuredCompany: '', immediateAction: '', daysLost: '0', reportable: false, reportedOn: '', reportReference: '', rootCause: '' })

export function SafetyTab({ projectId }: { projectId: string }) {
  const qc = useQueryClient()
  const canWrite = usePermission('PM_WRITE')
  const canApprove = usePermission('PM_APPROVE')
  const { ask, dialog } = useConfirm()
  const base = `/api/v1/projects/${projectId}/safety`
  const [form, setForm] = useState<Form | null>(null)
  const [openId, setOpenId] = useState<string | null>(null)
  const [talk, setTalk] = useState<{ talkDate: string; topic: string; presenter: string; attendees: string; notes: string } | null>(null)
  const [action, setAction] = useState<{ description: string; assignedToName: string; dueDate: string } | null>(null)
  const [err, setErr] = useState('')

  const q = useQuery<Overview>({ queryKey: ['pm-safety', projectId], queryFn: async () => one<Overview>(await apiClient.get(base)) })
  const refresh = () => qc.invalidateQueries({ queryKey: ['pm-safety', projectId] })
  if (q.isLoading) return <Empty>Loading…</Empty>
  if (q.isError || !q.data) return <ErrorLine text="Could not load the safety register." />
  const o = q.data
  const s = o.summary
  const open = o.incidents.find(i => i.id === openId) ?? null

  const set = (patch: Partial<Form>) => form && setForm({ ...form, ...patch })
  const changeType = (t: string) => form && setForm({ ...form, incidentType: t, reportable: form.id ? form.reportable : reportableSuggested(t, Number(form.daysLost) || 0) })

  const saveIncident = async () => {
    if (!form) return
    const days = Number(form.daysLost || 0)
    if (!form.description.trim()) { setErr('Describe what happened'); return }
    if (involvesPerson(form.incidentType) && !form.injuredName.trim()) { setErr('Name the injured person'); return }
    if (!Number.isInteger(days) || days < 0) { setErr('Days lost must be a whole number of zero or more'); return }
    setErr('')
    const body = { incidentType: form.incidentType, occurredOn: form.occurredOn, occurredTime: form.occurredTime || null, location: form.location || null, description: form.description,
      injuredName: form.injuredName || null, injuredCompany: form.injuredCompany || null, immediateAction: form.immediateAction || null, daysLost: days,
      reportable: form.reportable, reportedOn: form.reportedOn || null, reportReference: form.reportReference || null, rootCause: form.rootCause || null }
    try {
      const r = form.id ? await apiClient.put(`${base}/incidents/${form.id}`, body) : await apiClient.post(`${base}/incidents`, body)
      setForm(null); refresh(); setOpenId(one<Incident>(r).id)
    } catch (e) { setErr(await fail(e, 'Could not save the incident')) }
  }

  const call = async (path: string, ok: string) => {
    setErr('')
    try { await apiClient.post(`${base}/${path}`); toast.success(ok); refresh() } catch (e) { setErr(await fail(e, 'That did not work')) }
  }
  const close = async (i: Incident) => {
    if (await ask({ title: 'Close incident', message: `Close ${i.label}? It can no longer be changed.`, confirmLabel: 'Close incident' })) call(`incidents/${i.id}/close`, 'Incident closed')
  }
  const addAction = async (i: Incident) => {
    if (!action || !action.description.trim()) { setErr('Describe the action'); return }
    setErr('')
    try { await apiClient.post(`${base}/incidents/${i.id}/actions`, { description: action.description, assignedToName: action.assignedToName || null, dueDate: action.dueDate || null }); setAction(null); refresh() }
    catch (e) { setErr(await fail(e, 'Could not add the action')) }
  }
  const saveTalk = async () => {
    if (!talk || !talk.topic.trim()) { setErr('Give the talk a topic'); return }
    setErr('')
    try { await apiClient.post(`${base}/toolbox-talks`, { talkDate: talk.talkDate, topic: talk.topic, presenter: talk.presenter || null, attendees: talk.attendees || null, notes: talk.notes || null }); setTalk(null); refresh() }
    catch (e) { setErr(await fail(e, 'Could not save the talk')) }
  }

  return (
    <div style={{ display: 'grid', gap: 18 }}>
      <div style={{ ...card, display: 'flex', gap: 28, flexWrap: 'wrap' }}>
        <Stat label="Days since lost-time injury" value={s.daysSinceLostTime ?? 'None recorded'} tone={s.daysSinceLostTime === null || s.daysSinceLostTime > 30 ? 'good' : 'warn'} />
        <Stat label="Open incidents" value={s.open} tone={s.open > 0 ? 'warn' : 'good'} />
        <Stat label="Near misses" value={s.nearMisses} />
        <Stat label="Lost-time injuries" value={s.lostTime} sub={`${s.totalDaysLost} days lost`} tone={s.lostTime > 0 ? 'bad' : 'good'} />
        <Stat label="Reportable, not reported" value={s.reportableNotReported} tone={s.reportableNotReported > 0 ? 'bad' : 'good'} />
        <Stat label="Toolbox talks (30 days)" value={s.talksLast30Days} />
      </div>
      {err && !form && !talk && <ErrorLine text={err} />}

      <div style={card}>
        <SectionTitle right={<><Btn small onClick={() => downloadFile(`/api/v1/projects/${projectId}/safety/export`, 'safety-register.pdf')}>PDF register</Btn> {o.incidents.length > 0 && <Btn small onClick={() => downloadCsv('safety-incidents.csv', incidentsCsv(o.incidents))}>Export CSV</Btn>} {canWrite && <Btn small kind="primary" onClick={() => { setErr(''); setForm(blank()) }}>Record incident</Btn>}</>}>Incidents and near misses</SectionTitle>
        {o.incidents.length === 0 ? <Empty>Nothing recorded. Record near misses too: they are how incidents are prevented.</Empty> : (
          <table style={{ width: '100%', borderCollapse: 'collapse' }}>
            <thead><tr><th style={th}>Ref</th><th style={th}>Date</th><th style={th}>Type</th><th style={th}>What happened</th><th style={th}>Status</th><th style={th}>Actions</th></tr></thead>
            <tbody>
              {o.incidents.map(i => (
                <tr key={i.id} onClick={() => { setErr(''); setOpenId(i.id) }} style={{ cursor: 'pointer' }}>
                  <td style={{ ...td, fontWeight: 600 }}>{i.label}</td><td style={td}>{day(i.occurredOn)}</td>
                  <td style={td}>{typeLabel(i.incidentType)}{i.reportable && !i.reportedOn && <> <Pill tone="danger">Not reported</Pill></>}</td>
                  <td style={{ ...td, maxWidth: 360 }}>{i.description.length > 90 ? `${i.description.slice(0, 90)}…` : i.description}</td>
                  <td style={td}><Pill tone={TONE[i.status]}>{i.status.charAt(0) + i.status.slice(1).toLowerCase()}</Pill></td>
                  <td style={td}>{i.actions.length === 0 ? '—' : `${i.actions.length - i.openActions}/${i.actions.length} done`}</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </div>

      <div style={card}>
        <SectionTitle right={<>{o.talks.length > 0 && <Btn small onClick={() => downloadCsv('toolbox-talks.csv', talksCsv(o.talks))}>Export CSV</Btn>} {canWrite && <Btn small kind="primary" onClick={() => { setErr(''); setTalk({ talkDate: new Date().toISOString().slice(0, 10), topic: '', presenter: '', attendees: '', notes: '' }) }}>Record toolbox talk</Btn>}</>}>Toolbox talks</SectionTitle>
        {o.talks.length === 0 ? <Empty>No toolbox talks recorded yet.</Empty> : (
          <table style={{ width: '100%', borderCollapse: 'collapse' }}>
            <thead><tr><th style={th}>Date</th><th style={th}>Topic</th><th style={th}>Presenter</th><th style={{ ...th, textAlign: 'right' }}>Attended</th></tr></thead>
            <tbody>{o.talks.map(t => <tr key={t.id}><td style={td}>{day(t.talkDate)}</td><td style={td}>{t.topic}</td><td style={td}>{t.presenter ?? '—'}</td><td style={{ ...td, textAlign: 'right' }}>{t.attendeeCount}</td></tr>)}</tbody>
          </table>
        )}
      </div>

      {form && (
        <Dialog title={form.id ? 'Edit incident' : 'Record incident'} width={720} onClose={() => setForm(null)}
          footer={<><Btn onClick={() => setForm(null)}>Cancel</Btn><Btn kind="primary" onClick={saveIncident}>Save</Btn></>}>
          <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 12 }}>
            <Field label="Type"><select aria-label="Incident type" style={inp} value={form.incidentType} onChange={e => changeType(e.target.value)}>
              {INCIDENT_TYPES.map(t => <option key={t.key} value={t.key}>{t.label}</option>)}</select></Field>
            <Field label="Location"><input style={inp} maxLength={200} value={form.location} onChange={e => set({ location: e.target.value })} /></Field>
            <Field label="Date"><input style={inp} type="date" value={form.occurredOn} onChange={e => set({ occurredOn: e.target.value })} /></Field>
            <Field label="Time (optional)"><input style={inp} type="time" value={form.occurredTime} onChange={e => set({ occurredTime: e.target.value })} /></Field>
            {involvesPerson(form.incidentType) && <>
              <Field label="Injured person"><input aria-label="Injured person" style={inp} maxLength={200} value={form.injuredName} onChange={e => set({ injuredName: e.target.value })} /></Field>
              <Field label="Their company"><input style={inp} maxLength={200} value={form.injuredCompany} onChange={e => set({ injuredCompany: e.target.value })} /></Field>
            </>}
            <Field label="Days lost"><input aria-label="Days lost" style={inp} type="number" min="0" step="1" value={form.daysLost} onChange={e => set({ daysLost: e.target.value })} /></Field>
          </div>
          <Field label="What happened"><textarea aria-label="What happened" style={{ ...inp, minHeight: 70 }} value={form.description} onChange={e => set({ description: e.target.value })} /></Field>
          <Field label="Immediate action taken"><textarea style={{ ...inp, minHeight: 50 }} value={form.immediateAction} onChange={e => set({ immediateAction: e.target.value })} /></Field>
          <Field label="Root cause" hint="Needed before the incident can be closed."><textarea style={{ ...inp, minHeight: 50 }} value={form.rootCause} onChange={e => set({ rootCause: e.target.value })} /></Field>
          <label style={{ display: 'block', margin: '8px 0' }}><input type="checkbox" checked={form.reportable} onChange={e => set({ reportable: e.target.checked })} /> Reportable to the authorities
            <span style={muted}> (suggested for serious injuries; your safety officer decides)</span></label>
          {form.reportable && (
            <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 12 }}>
              <Field label="Date reported"><input style={inp} type="date" value={form.reportedOn} onChange={e => set({ reportedOn: e.target.value })} /></Field>
              <Field label="Report reference"><input style={inp} maxLength={100} value={form.reportReference} onChange={e => set({ reportReference: e.target.value })} /></Field>
            </div>
          )}
          {err && <ErrorLine text={err} />}
        </Dialog>
      )}

      {open && (
        <Dialog title={<>{open.label} · {typeLabel(open.incidentType)} <Pill tone={TONE[open.status]}>{open.status.charAt(0) + open.status.slice(1).toLowerCase()}</Pill></>} width={720} onClose={() => { setOpenId(null); setAction(null) }}
          footer={<>
            <Btn onClick={() => { setOpenId(null); setAction(null) }}>Close window</Btn>
            {canWrite && open.status !== 'CLOSED' && <Btn onClick={() => { setOpenId(null); setErr(''); setForm({ id: open.id, incidentType: open.incidentType, occurredOn: open.occurredOn, occurredTime: open.occurredTime?.slice(0, 5) ?? '',
              location: open.location ?? '', description: open.description, injuredName: open.injuredName ?? '', injuredCompany: open.injuredCompany ?? '', immediateAction: open.immediateAction ?? '',
              daysLost: String(open.daysLost), reportable: open.reportable, reportedOn: open.reportedOn ?? '', reportReference: open.reportReference ?? '', rootCause: open.rootCause ?? '' }) }}>Edit</Btn>}
            {canWrite && open.status === 'OPEN' && <Btn onClick={() => call(`incidents/${open.id}/investigate`, 'Marked as investigating')}>Start investigation</Btn>}
            {canApprove && open.status !== 'CLOSED' && <Btn kind="primary" onClick={() => close(open)}>Close incident</Btn>}
          </>}>
          <div style={{ marginBottom: 8 }}>{day(open.occurredOn)}{open.occurredTime ? ` at ${open.occurredTime.slice(0, 5)}` : ''}{open.location ? `, ${open.location}` : ''}</div>
          <div style={{ marginBottom: 8 }}>{open.description}</div>
          {open.injuredName && <div style={muted}>Injured: {open.injuredName}{open.injuredCompany ? ` (${open.injuredCompany})` : ''}. Days lost: {open.daysLost}.</div>}
          {open.immediateAction && <div style={muted}>Immediate action: {open.immediateAction}</div>}
          <div style={muted}>Root cause: {open.rootCause ?? 'not recorded yet'}</div>
          {open.reportable && <div style={{ ...muted, color: open.reportedOn ? undefined : 'var(--hf-danger-text)' }}>Reportable. {open.reportedOn ? `Reported ${day(open.reportedOn)}${open.reportReference ? `, ref ${open.reportReference}` : ''}.` : 'Not reported yet.'}</div>}
          {open.closedByName && <div style={muted}>Closed by {open.closedByName}.</div>}
          <div style={{ ...muted, fontWeight: 700, margin: '12px 0 6px' }}>Corrective actions</div>
          {open.actions.length === 0 && <div style={muted}>None yet.</div>}
          {open.actions.map(a => (
            <div key={a.id} style={{ display: 'flex', gap: 8, alignItems: 'center', marginBottom: 4 }}>
              <input type="checkbox" aria-label={`Done: ${a.description}`} checked={!!a.doneOn} disabled={!canWrite || open.status === 'CLOSED'}
                onChange={() => call(`incidents/${open.id}/actions/${a.id}/${a.doneOn ? 'reopen' : 'done'}`, a.doneOn ? 'Action reopened' : 'Action done')} />
              <span style={{ textDecoration: a.doneOn ? 'line-through' : undefined }}>{a.description}</span>
              <span style={muted}>{a.assignedToName ?? ''}{a.dueDate ? ` · due ${day(a.dueDate)}` : ''}</span>
            </div>
          ))}
          {canWrite && open.status !== 'CLOSED' && (action ? (
            <div style={{ display: 'grid', gridTemplateColumns: '1fr 160px 150px auto', gap: 8, marginTop: 8 }}>
              <input aria-label="Action description" style={inp} placeholder="What must be done" value={action.description} onChange={e => setAction({ ...action, description: e.target.value })} />
              <input style={inp} placeholder="Who" value={action.assignedToName} onChange={e => setAction({ ...action, assignedToName: e.target.value })} />
              <input style={inp} type="date" value={action.dueDate} onChange={e => setAction({ ...action, dueDate: e.target.value })} />
              <Btn small kind="primary" onClick={() => addAction(open)}>Add</Btn>
            </div>
          ) : <div style={{ marginTop: 8 }}><Btn small onClick={() => setAction({ description: '', assignedToName: '', dueDate: '' })}>Add action</Btn></div>)}
          {err && <ErrorLine text={err} />}
        </Dialog>
      )}

      {talk && (
        <Dialog title="Record toolbox talk" onClose={() => setTalk(null)} footer={<><Btn onClick={() => setTalk(null)}>Cancel</Btn><Btn kind="primary" onClick={saveTalk}>Save</Btn></>}>
          <Field label="Date"><input style={inp} type="date" value={talk.talkDate} onChange={e => setTalk({ ...talk, talkDate: e.target.value })} /></Field>
          <Field label="Topic"><input aria-label="Topic" style={inp} maxLength={300} value={talk.topic} onChange={e => setTalk({ ...talk, topic: e.target.value })} /></Field>
          <Field label="Presenter"><input style={inp} maxLength={200} value={talk.presenter} onChange={e => setTalk({ ...talk, presenter: e.target.value })} /></Field>
          <Field label="Attendees" hint="One name per line. The count is worked out for you."><textarea aria-label="Attendees" style={{ ...inp, minHeight: 90 }} value={talk.attendees} onChange={e => setTalk({ ...talk, attendees: e.target.value })} /></Field>
          <Field label="Notes"><textarea style={{ ...inp, minHeight: 50 }} value={talk.notes} onChange={e => setTalk({ ...talk, notes: e.target.value })} /></Field>
          {err && <ErrorLine text={err} />}
        </Dialog>
      )}
      <PermitsPanel projectId={projectId} />
      {dialog}
    </div>
  )
}
