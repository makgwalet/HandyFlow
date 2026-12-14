// src/pages/projects/tabs/SubmittalRegister.tsx
// The drawings and submittals register: latest revision of each, status, spec section, needed-by date, who it is waiting on, days late.
import { useState } from 'react'
import { useQueryClient } from '@tanstack/react-query'
import { apiClient } from '../../../api/client'
import { usePermission } from '../../../hooks/usePermission'
import { BALL_LABEL, daysOverdue, isOpen, register, type RegDoc } from '../submittalRegister'
import { Btn, Dialog, Empty, ErrorLine, Field, Pill, Stat, card, day, fail, inp, muted, td, th } from './pmKit'

export function SubmittalRegister({ projectId, docs }: { projectId: string; docs: RegDoc[] }) {
  const qc = useQueryClient()
  const canWrite = usePermission('PM_WRITE')
  const [openOnly, setOpenOnly] = useState(true)
  const [edit, setEdit] = useState<{ doc: RegDoc; spec: string; due: string; ball: string } | null>(null)
  const [err, setErr] = useState('')

  const all = register(docs)
  const rows = openOnly ? all.filter(d => isOpen(d.status)) : all
  const late = all.filter(d => daysOverdue(d) > 0).length

  const save = async () => {
    if (!edit) return
    setErr('')
    try {
      await apiClient.put(`/api/v1/projects/documents/${edit.doc.id}/tracking`, { specSection: edit.spec.trim() || null, dueDate: edit.due || null, ballInCourt: edit.ball || null })
      setEdit(null); qc.invalidateQueries({ queryKey: ['pm-docs', projectId] })
    } catch (e) { setErr(await fail(e, 'Could not save')) }
  }

  return (
    <div style={{ display: 'grid', gap: 14 }}>
      <div style={{ ...card, display: 'flex', gap: 28, alignItems: 'center', flexWrap: 'wrap' }}>
        <Stat label="On the register" value={all.length} />
        <Stat label="Open" value={all.filter(d => isOpen(d.status)).length} />
        <Stat label="Late" value={late} tone={late > 0 ? 'bad' : 'good'} />
        <label style={{ marginLeft: 'auto', ...muted }}><input type="checkbox" checked={openOnly} onChange={e => setOpenOnly(e.target.checked)} /> Open only</label>
      </div>
      {rows.length === 0 ? <Empty>No drawings or submittals {openOnly ? 'waiting' : 'yet'}. Upload one with the type Drawings or Submittals.</Empty> : (
        <div style={{ ...card, overflowX: 'auto' }}>
          <table style={{ width: '100%', borderCollapse: 'collapse' }}>
            <thead><tr><th style={th}>Number</th><th style={th}>Title</th><th style={th}>Type</th><th style={th}>Rev</th><th style={th}>Status</th><th style={th}>Spec</th>
              <th style={th}>Needed by</th><th style={th}>Waiting on</th><th style={th} /></tr></thead>
            <tbody>
              {rows.map(d => {
                const late = daysOverdue(d)
                return (
                  <tr key={d.id}>
                    <td style={{ ...td, fontWeight: 600 }}>{d.documentNumber ?? '—'}</td><td style={td}>{d.title}</td>
                    <td style={td}>{d.documentType === 'DRAWING' ? 'Drawing' : 'Submittal'}</td><td style={td}>{d.revision ?? '—'}</td>
                    <td style={td}><Pill tone={d.status === 'APPROVED' ? 'success' : d.status === 'REJECTED' ? 'danger' : d.status === 'FOR_REVIEW' ? 'info' : 'neutral'}>{d.status.replace('_', ' ').toLowerCase()}</Pill></td>
                    <td style={td}>{d.specSection ?? '—'}</td>
                    <td style={td}>{d.dueDate ? day(d.dueDate) : '—'}{late > 0 && <> <Pill tone="danger">{late} day{late === 1 ? '' : 's'} late</Pill></>}</td>
                    <td style={td}>{d.ballInCourt ? BALL_LABEL[d.ballInCourt] : '—'}</td>
                    <td style={{ ...td, textAlign: 'right' }}>{canWrite && <Btn small kind="ghost" onClick={() => { setErr(''); setEdit({ doc: d, spec: d.specSection ?? '', due: d.dueDate ?? '', ball: d.ballInCourt ?? '' }) }}>Track</Btn>}</td>
                  </tr>
                )
              })}
            </tbody>
          </table>
        </div>
      )}
      {edit && (
        <Dialog title={`Track ${edit.doc.documentNumber ?? edit.doc.title}`} onClose={() => setEdit(null)}
          footer={<><Btn onClick={() => setEdit(null)}>Cancel</Btn><Btn kind="primary" onClick={save}>Save</Btn></>}>
          <Field label="Spec section"><input style={inp} maxLength={60} placeholder="e.g. 03 30 00 Concrete" value={edit.spec} onChange={e => setEdit({ ...edit, spec: e.target.value })} /></Field>
          <Field label="Needed by"><input style={inp} type="date" value={edit.due} onChange={e => setEdit({ ...edit, due: e.target.value })} /></Field>
          <Field label="Waiting on">
            <select aria-label="Waiting on" style={inp} value={edit.ball} onChange={e => setEdit({ ...edit, ball: e.target.value })}>
              <option value="">Nobody</option>
              {Object.entries(BALL_LABEL).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
            </select>
          </Field>
          {err && <ErrorLine text={err} />}
        </Dialog>
      )}
    </div>
  )
}
