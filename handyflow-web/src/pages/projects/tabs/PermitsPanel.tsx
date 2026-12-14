// src/pages/projects/tabs/PermitsPanel.tsx
// Permits to work and site inductions, shown under the incidents on the Safety tab.
import { useState } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { apiClient } from '../../../api/client'
import { usePermission } from '../../../hooks/usePermission'
import { useConfirm } from '../useConfirm'
import { Btn, Dialog, Empty, ErrorLine, Field, Pill, SectionTitle, Stat, card, day, fail, inp, one, td, th } from './pmKit'
import { downloadCsv } from '../../invoicing/csv'
import { inductionsCsv, permitsCsv } from '../safetyExport'
import { PERMIT_TYPES, permitTypeLabel, stateLabel, stateTone } from '../safety'

interface Permit { id: string; label: string; permitType: string; description: string; location: string | null; holderName: string; holderCompany: string | null
  precautions: string | null; validFrom: string; validUntil: string; status: string; state: string; issuedByName: string | null; closedOn: string | null; closeNote: string | null }
interface Induction { id: string; personName: string; company: string | null; inductedOn: string; validUntil: string | null; topics: string | null; inductedBy: string | null; state: string }
interface Overview { summary: { activePermits: number; expiredPermits: number; inductedPeople: number; inductionsExpiring: number; inductionsExpired: number }; permits: Permit[]; inductions: Induction[] }

const today = () => new Date().toISOString().slice(0, 10)

export function PermitsPanel({ projectId }: { projectId: string }) {
  const qc = useQueryClient()
  const canWrite = usePermission('PM_WRITE')
  const canApprove = usePermission('PM_APPROVE')
  const { ask, dialog } = useConfirm()
  const base = `/api/v1/projects/${projectId}/safety`
  const [permit, setPermit] = useState<{ permitType: string; description: string; location: string; holderName: string; holderCompany: string; precautions: string; validFrom: string; validUntil: string } | null>(null)
  const [ind, setInd] = useState<{ personName: string; company: string; inductedOn: string; validUntil: string; topics: string } | null>(null)
  const [err, setErr] = useState('')

  const q = useQuery<Overview>({ queryKey: ['pm-permits', projectId], queryFn: async () => one<Overview>(await apiClient.get(`${base}/permits-overview`)) })
  const refresh = () => qc.invalidateQueries({ queryKey: ['pm-permits', projectId] })
  if (q.isLoading) return <Empty>Loading…</Empty>
  if (q.isError || !q.data) return <ErrorLine text="Could not load permits and inductions." />
  const o = q.data

  const issue = async () => {
    if (!permit) return
    if (!permit.description.trim()) { setErr('Describe the work'); return }
    if (!permit.holderName.trim()) { setErr('Name the person the permit is issued to'); return }
    if (permit.validUntil < permit.validFrom) { setErr('The permit cannot end before it starts'); return }
    setErr('')
    try {
      await apiClient.post(`${base}/permits`, { ...permit, location: permit.location || null, holderCompany: permit.holderCompany || null, precautions: permit.precautions || null })
      setPermit(null); refresh()
    } catch (e) { setErr(await fail(e, 'Could not issue the permit')) }
  }
  const finish = async (p: Permit, cancel: boolean) => {
    if (!(await ask({ title: cancel ? 'Cancel permit' : 'Close permit', message: `${cancel ? 'Cancel' : 'Close'} ${p.label}? The work it covered must stop.`, confirmLabel: cancel ? 'Cancel permit' : 'Close permit' }))) return
    setErr('')
    try { await apiClient.post(`${base}/permits/${p.id}/${cancel ? 'cancel' : 'close'}`, {}); refresh() } catch (e) { setErr(await fail(e, 'That did not work')) }
  }
  const induct = async () => {
    if (!ind) return
    if (!ind.personName.trim()) { setErr('Name the person'); return }
    if (ind.validUntil && ind.validUntil < ind.inductedOn) { setErr('The induction cannot expire before it happened'); return }
    setErr('')
    try { await apiClient.post(`${base}/inductions`, { ...ind, company: ind.company || null, validUntil: ind.validUntil || null, topics: ind.topics || null }); setInd(null); refresh() }
    catch (e) { setErr(await fail(e, 'Could not save the induction')) }
  }

  return (
    <div style={{ display: 'grid', gap: 18 }}>
      <div style={{ ...card, display: 'flex', gap: 28, flexWrap: 'wrap' }}>
        <Stat label="Active permits" value={o.summary.activePermits} />
        <Stat label="Expired, still open" value={o.summary.expiredPermits} tone={o.summary.expiredPermits > 0 ? 'bad' : 'good'} />
        <Stat label="People inducted" value={o.summary.inductedPeople} />
        <Stat label="Inductions expiring (30 days)" value={o.summary.inductionsExpiring} tone={o.summary.inductionsExpiring > 0 ? 'warn' : 'good'} />
        <Stat label="Inductions expired" value={o.summary.inductionsExpired} tone={o.summary.inductionsExpired > 0 ? 'bad' : 'good'} />
      </div>
      {err && !permit && !ind && <ErrorLine text={err} />}

      <div style={card}>
        <SectionTitle right={<>{o.permits.length > 0 && <Btn small onClick={() => downloadCsv('work-permits.csv', permitsCsv(o.permits))}>Export CSV</Btn>} {canApprove && <Btn small kind="primary" onClick={() => { setErr(''); setPermit({ permitType: 'HOT_WORK', description: '', location: '', holderName: '', holderCompany: '', precautions: '', validFrom: today(), validUntil: today() }) }}>Issue permit</Btn>}</>}>Permits to work</SectionTitle>
        {o.permits.length === 0 ? <Empty>No permits issued yet.</Empty> : (
          <table style={{ width: '100%', borderCollapse: 'collapse' }}>
            <thead><tr><th style={th}>Ref</th><th style={th}>Type</th><th style={th}>Work</th><th style={th}>Issued to</th><th style={th}>Valid</th><th style={th}>State</th><th style={th} /></tr></thead>
            <tbody>{o.permits.map(p => (
              <tr key={p.id}>
                <td style={{ ...td, fontWeight: 600 }}>{p.label}</td><td style={td}>{permitTypeLabel(p.permitType)}</td>
                <td style={{ ...td, maxWidth: 280 }} title={p.precautions ?? undefined}>{p.description}{p.location ? ` (${p.location})` : ''}</td>
                <td style={td}>{p.holderName}{p.holderCompany ? `, ${p.holderCompany}` : ''}</td>
                <td style={td}>{day(p.validFrom)} to {day(p.validUntil)}</td>
                <td style={td}><Pill tone={stateTone(p.state)}>{stateLabel(p.state)}</Pill></td>
                <td style={{ ...td, whiteSpace: 'nowrap' }}>
                  {p.status === 'ISSUED' && canWrite && <Btn small onClick={() => finish(p, false)}>Close</Btn>}{' '}
                  {p.status === 'ISSUED' && canApprove && <Btn small onClick={() => finish(p, true)}>Cancel</Btn>}
                </td>
              </tr>))}</tbody>
          </table>
        )}
      </div>

      <div style={card}>
        <SectionTitle right={<>{o.inductions.length > 0 && <Btn small onClick={() => downloadCsv('site-inductions.csv', inductionsCsv(o.inductions))}>Export CSV</Btn>} {canWrite && <Btn small kind="primary" onClick={() => { setErr(''); setInd({ personName: '', company: '', inductedOn: today(), validUntil: '', topics: '' }) }}>Record induction</Btn>}</>}>Site inductions</SectionTitle>
        {o.inductions.length === 0 ? <Empty>No inductions recorded yet.</Empty> : (
          <table style={{ width: '100%', borderCollapse: 'collapse' }}>
            <thead><tr><th style={th}>Person</th><th style={th}>Company</th><th style={th}>Inducted</th><th style={th}>Valid until</th><th style={th}>State</th></tr></thead>
            <tbody>{o.inductions.map(i => (
              <tr key={i.id}><td style={td} title={i.topics ?? undefined}>{i.personName}</td><td style={td}>{i.company ?? '—'}</td><td style={td}>{day(i.inductedOn)}</td>
                <td style={td}>{i.validUntil ? day(i.validUntil) : '—'}</td><td style={td}><Pill tone={stateTone(i.state)}>{stateLabel(i.state)}</Pill></td></tr>))}</tbody>
          </table>
        )}
      </div>

      {permit && (
        <Dialog title="Issue permit to work" width={680} onClose={() => setPermit(null)} footer={<><Btn onClick={() => setPermit(null)}>Cancel</Btn><Btn kind="primary" onClick={issue}>Issue permit</Btn></>}>
          <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 12 }}>
            <Field label="Type"><select aria-label="Permit type" style={inp} value={permit.permitType} onChange={e => setPermit({ ...permit, permitType: e.target.value })}>
              {PERMIT_TYPES.map(t => <option key={t.key} value={t.key}>{t.label}</option>)}</select></Field>
            <Field label="Location"><input style={inp} maxLength={200} value={permit.location} onChange={e => setPermit({ ...permit, location: e.target.value })} /></Field>
            <Field label="Issued to"><input aria-label="Issued to" style={inp} maxLength={200} value={permit.holderName} onChange={e => setPermit({ ...permit, holderName: e.target.value })} /></Field>
            <Field label="Their company"><input style={inp} maxLength={200} value={permit.holderCompany} onChange={e => setPermit({ ...permit, holderCompany: e.target.value })} /></Field>
            <Field label="Valid from"><input style={inp} type="date" value={permit.validFrom} onChange={e => setPermit({ ...permit, validFrom: e.target.value })} /></Field>
            <Field label="Valid until"><input style={inp} type="date" value={permit.validUntil} onChange={e => setPermit({ ...permit, validUntil: e.target.value })} /></Field>
          </div>
          <Field label="Work covered"><textarea aria-label="Work covered" style={{ ...inp, minHeight: 60 }} value={permit.description} onChange={e => setPermit({ ...permit, description: e.target.value })} /></Field>
          <Field label="Precautions and conditions"><textarea style={{ ...inp, minHeight: 70 }} value={permit.precautions} onChange={e => setPermit({ ...permit, precautions: e.target.value })} /></Field>
          {err && <ErrorLine text={err} />}
        </Dialog>
      )}

      {ind && (
        <Dialog title="Record site induction" onClose={() => setInd(null)} footer={<><Btn onClick={() => setInd(null)}>Cancel</Btn><Btn kind="primary" onClick={induct}>Save</Btn></>}>
          <Field label="Person"><input aria-label="Person" style={inp} maxLength={200} value={ind.personName} onChange={e => setInd({ ...ind, personName: e.target.value })} /></Field>
          <Field label="Company"><input style={inp} maxLength={200} value={ind.company} onChange={e => setInd({ ...ind, company: e.target.value })} /></Field>
          <Field label="Inducted on"><input style={inp} type="date" value={ind.inductedOn} onChange={e => setInd({ ...ind, inductedOn: e.target.value })} /></Field>
          <Field label="Valid until (optional)" hint="Leave empty if the induction does not expire."><input style={inp} type="date" value={ind.validUntil} onChange={e => setInd({ ...ind, validUntil: e.target.value })} /></Field>
          <Field label="Topics covered"><textarea style={{ ...inp, minHeight: 50 }} maxLength={1000} value={ind.topics} onChange={e => setInd({ ...ind, topics: e.target.value })} /></Field>
          {err && <ErrorLine text={err} />}
        </Dialog>
      )}
      {dialog}
    </div>
  )
}
