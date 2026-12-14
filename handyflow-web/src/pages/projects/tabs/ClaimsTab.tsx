// src/pages/projects/tabs/ClaimsTab.tsx
// Progress claims: the contract lines (what the client agreed to pay for each part of the work) and the monthly claims against them.
// A claim states how much of each line is complete in total; it asks for the change since the last claim, after retention.
// Certifying, invoicing and releasing retention come in later steps; this tab only prepares and submits the claim.
import { useMemo, useState } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { apiClient } from '../../../api/client'
import { usePermission } from '../../../hooks/usePermission'
import { toast } from '../../../store/toast.store'
import { useConfirm } from '../useConfirm'
import { liveTotals, lineProblems, type ClaimLineRow } from '../claimMath'
import { BoqImportDialog } from './BoqImportDialog'
import { Btn, Dialog, Empty, ErrorLine, Field, Pill, SectionTitle, card, day, fail, inp, list, money, muted, one, td, th } from './pmKit'

interface ContractLine { id: string; lineNumber: number; description: string; amount: number; changeOrderId: string | null; claimedToDate: number }
interface Claim {
  id: string; claimNumber: number; periodEnd: string; status: 'DRAFT' | 'SUBMITTED' | 'CANCELLED'; retentionPct: number
  grossToDate: number; retentionToDate: number; netToDate: number; amountDue: number; notes: string | null; createdByName: string | null
  submittedAt: string | null; createdAt: string
}
interface ClaimDetail { claim: Claim; lines: (ClaimLineRow & { thisPeriod: number; percentComplete: number })[] }

const TONE = { DRAFT: 'warning', SUBMITTED: 'info', CANCELLED: 'neutral' } as const
const today = () => new Date(Date.now() - new Date().getTimezoneOffset() * 60000).toISOString().slice(0, 10)

export function ClaimsTab({ projectId }: { projectId: string }) {
  const qc = useQueryClient()
  const canCost = usePermission('PM_COST_READ')
  const canWrite = usePermission('PM_WRITE') && canCost
  const { ask, dialog } = useConfirm()
  const [editLine, setEditLine] = useState<{ id: string | null; description: string; amount: string } | null>(null)
  const [openId, setOpenId] = useState<string | null>(null)
  const [newClaim, setNewClaim] = useState<{ periodEnd: string; retentionPct: string } | null>(null)
  const [err, setErr] = useState('')

  const linesQ = useQuery<ContractLine[]>({
    queryKey: ['pm-contract-lines', projectId], enabled: canCost,
    queryFn: async () => list<ContractLine>(await apiClient.get(`/api/v1/projects/${projectId}/contract-lines`)),
  })
  const claimsQ = useQuery<Claim[]>({
    queryKey: ['pm-claims', projectId], enabled: canCost,
    queryFn: async () => list<Claim>(await apiClient.get(`/api/v1/projects/${projectId}/claims`)),
  })
  const [boqOpen, setBoqOpen] = useState(false)
  const refresh = () => { qc.invalidateQueries({ queryKey: ['pm-contract-lines', projectId] }); qc.invalidateQueries({ queryKey: ['pm-claims', projectId] }) }

  if (!canCost) return <Empty>Claims show contract values, so they are only for people who may see project costs.</Empty>

  const lines = linesQ.data ?? []
  const claims = claimsQ.data ?? []
  const contractTotal = lines.reduce((s, l) => s + l.amount, 0)

  const run = async (fn: () => Promise<unknown>, ok: string) => {
    setErr('')
    try { await fn(); toast.success(ok); refresh() } catch (e) { setErr(await fail(e, 'That did not work')) }
  }

  const saveLine = async () => {
    if (!editLine) return
    const amount = Number(editLine.amount)
    if (!editLine.description.trim() || !Number.isFinite(amount) || amount < 0) { setErr('Give the line a description and an amount of zero or more'); return }
    setErr('')
    try {
      const body = { description: editLine.description.trim(), amount }
      if (editLine.id) await apiClient.put(`/api/v1/projects/${projectId}/contract-lines/${editLine.id}`, body)
      else await apiClient.post(`/api/v1/projects/${projectId}/contract-lines`, body)
      setEditLine(null); refresh()
    } catch (e) { setErr(await fail(e, 'Could not save the line')) }
  }

  const removeLine = async (l: ContractLine) => {
    if (await ask({ title: 'Remove contract line', message: `Remove line ${l.lineNumber}, "${l.description}"?`, confirmLabel: 'Remove', danger: true }))
      run(() => apiClient.delete(`/api/v1/projects/${projectId}/contract-lines/${l.id}`), 'Line removed')
  }

  const startClaim = async () => {
    if (!newClaim) return
    setErr('')
    try {
      const pct = newClaim.retentionPct.trim() === '' ? null : Number(newClaim.retentionPct)
      const r = await apiClient.post(`/api/v1/projects/${projectId}/claims`, { periodEnd: newClaim.periodEnd, retentionPct: pct })
      setNewClaim(null); refresh(); setOpenId(one<ClaimDetail>(r).claim.id)
    } catch (e) { setErr(await fail(e, 'Could not start the claim')) }
  }

  return (
    <div style={{ display: 'grid', gap: 18 }}>
      {boqOpen && <BoqImportDialog projectId={projectId} onClose={() => setBoqOpen(false)} onImported={refresh} />}
      <div style={card}>
        <SectionTitle right={canWrite && (
          <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap' }}>
            {lines.length === 0 && <Btn small onClick={() => run(() => apiClient.post(`/api/v1/projects/${projectId}/contract-lines/quick-start`), 'Line added')}>One line for the whole contract</Btn>}
            <Btn small onClick={() => run(() => apiClient.post(`/api/v1/projects/${projectId}/contract-lines/add-variations`), 'Variations checked')}>Add approved variations</Btn>
            <Btn small onClick={() => setBoqOpen(true)}>Import BoQ</Btn>
            <Btn small kind="primary" onClick={() => { setErr(''); setEditLine({ id: null, description: '', amount: '' }) }}>Add line</Btn>
          </div>
        )}>Contract lines</SectionTitle>
        {linesQ.isLoading ? <div style={muted}>Loading…</div> : lines.length === 0 ? (
          <Empty>No contract lines yet. Add the lines of the agreed price (a bill of quantities), or use one line for the whole contract.</Empty>
        ) : (
          <table style={{ width: '100%', borderCollapse: 'collapse' }}>
            <thead><tr><th style={th}>#</th><th style={th}>Description</th><th style={{ ...th, textAlign: 'right' }}>Contract amount</th><th style={{ ...th, textAlign: 'right' }}>Claimed to date</th><th style={th} /></tr></thead>
            <tbody>
              {lines.map(l => (
                <tr key={l.id}>
                  <td style={td}>{l.lineNumber}</td>
                  <td style={td}>{l.description}{l.changeOrderId && <> <Pill tone="info">Variation</Pill></>}</td>
                  <td style={{ ...td, textAlign: 'right' }}>{money(l.amount, 2)}</td>
                  <td style={{ ...td, textAlign: 'right' }}>{money(l.claimedToDate, 2)}</td>
                  <td style={{ ...td, textAlign: 'right', whiteSpace: 'nowrap' }}>
                    {canWrite && <>
                      <Btn small kind="ghost" onClick={() => { setErr(''); setEditLine({ id: l.id, description: l.description, amount: String(l.amount) }) }}>Edit</Btn>
                      <Btn small kind="ghost" onClick={() => removeLine(l)}>Remove</Btn>
                    </>}
                  </td>
                </tr>
              ))}
              <tr><td style={td} /><td style={{ ...td, fontWeight: 700 }}>Total</td><td style={{ ...td, textAlign: 'right', fontWeight: 700 }}>{money(contractTotal, 2)}</td><td style={td} colSpan={2} /></tr>
            </tbody>
          </table>
        )}
      </div>

      <div style={card}>
        <SectionTitle right={canWrite && lines.length > 0 && (
          <Btn small kind="primary" onClick={() => { setErr(''); setNewClaim({ periodEnd: today(), retentionPct: '' }) }}>New claim</Btn>
        )}>Progress claims</SectionTitle>
        {claimsQ.isLoading ? <div style={muted}>Loading…</div> : claims.length === 0 ? (
          <Empty>No claims yet.</Empty>
        ) : (
          <table style={{ width: '100%', borderCollapse: 'collapse' }}>
            <thead><tr><th style={th}>Claim</th><th style={th}>Period end</th><th style={th}>Status</th><th style={{ ...th, textAlign: 'right' }}>Gross to date</th><th style={{ ...th, textAlign: 'right' }}>Retention</th><th style={{ ...th, textAlign: 'right' }}>This claim</th></tr></thead>
            <tbody>
              {claims.map(c => (
                <tr key={c.id} onClick={() => setOpenId(c.id)} style={{ cursor: 'pointer' }}>
                  <td style={{ ...td, fontWeight: 600 }}>Claim {c.claimNumber}</td>
                  <td style={td}>{day(c.periodEnd)}</td>
                  <td style={td}><Pill tone={TONE[c.status]}>{c.status === 'DRAFT' ? 'Draft' : c.status === 'SUBMITTED' ? 'Submitted' : 'Cancelled'}</Pill></td>
                  <td style={{ ...td, textAlign: 'right' }}>{money(c.grossToDate, 2)}</td>
                  <td style={{ ...td, textAlign: 'right' }}>{money(c.retentionToDate, 2)}</td>
                  <td style={{ ...td, textAlign: 'right', fontWeight: 700 }}>{money(c.amountDue, 2)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
        {err && !editLine && !newClaim && !openId && <ErrorLine text={err} />}
      </div>

      {editLine && (
        <Dialog title={editLine.id ? 'Edit contract line' : 'Add contract line'} onClose={() => setEditLine(null)}
          footer={<><Btn onClick={() => setEditLine(null)}>Cancel</Btn><Btn kind="primary" onClick={saveLine}>Save</Btn></>}>
          <Field label="Description"><input style={inp} value={editLine.description} maxLength={300} onChange={e => setEditLine({ ...editLine, description: e.target.value })} /></Field>
          <Field label="Contract amount (R, excluding VAT)"><input style={inp} type="number" min="0" step="0.01" value={editLine.amount} onChange={e => setEditLine({ ...editLine, amount: e.target.value })} /></Field>
          {err && <ErrorLine text={err} />}
        </Dialog>
      )}

      {newClaim && (
        <Dialog title="New progress claim" onClose={() => setNewClaim(null)}
          footer={<><Btn onClick={() => setNewClaim(null)}>Cancel</Btn><Btn kind="primary" onClick={startClaim}>Start claim</Btn></>}>
          <Field label="Period end"><input style={inp} type="date" value={newClaim.periodEnd} onChange={e => setNewClaim({ ...newClaim, periodEnd: e.target.value })} /></Field>
          <Field label="Retention %" hint="Leave blank to use the project's retention."><input style={inp} type="number" min="0" max="100" step="0.01" value={newClaim.retentionPct} onChange={e => setNewClaim({ ...newClaim, retentionPct: e.target.value })} /></Field>
          {err && <ErrorLine text={err} />}
        </Dialog>
      )}

      {openId && <ClaimDialog projectId={projectId} claimId={openId} canWrite={canWrite} onClose={() => { setOpenId(null); refresh() }} />}
      {dialog}
    </div>
  )
}

function ClaimDialog({ projectId, claimId, canWrite, onClose }: { projectId: string; claimId: string; canWrite: boolean; onClose: () => void }) {
  const qc = useQueryClient()
  const { ask, dialog } = useConfirm()
  const q = useQuery<ClaimDetail>({
    queryKey: ['pm-claim', claimId],
    queryFn: async () => one<ClaimDetail>(await apiClient.get(`/api/v1/projects/${projectId}/claims/${claimId}`)),
  })
  const [typed, setTyped] = useState<Record<string, string>>({})
  const [retention, setRetention] = useState<string | null>(null)
  const [periodEnd, setPeriodEnd] = useState<string | null>(null)
  const [notes, setNotes] = useState<string | null>(null)
  const [err, setErr] = useState('')
  const [busy, setBusy] = useState(false)

  const d = q.data
  const editable = !!d && d.claim.status === 'DRAFT' && canWrite
  const rows = useMemo<ClaimLineRow[]>(() => (d?.lines ?? []).map(l => ({
    ...l, cumulative: typed[l.contractLineId] !== undefined ? Number(typed[l.contractLineId]) : l.cumulative,
  })), [d, typed])

  if (!d) return <Dialog title="Claim" onClose={onClose}><div style={muted}>{q.isError ? 'Could not load the claim.' : 'Loading…'}</div></Dialog>

  const c = d.claim
  const pct = retention !== null ? Number(retention) : c.retentionPct
  const previousNet = c.netToDate - c.amountDue
  const t = liveTotals(rows, pct, previousNet)
  const problems = editable ? lineProblems(rows) : []
  const dirty = Object.keys(typed).length > 0 || retention !== null || periodEnd !== null || notes !== null

  const body = () => ({
    periodEnd: periodEnd ?? c.periodEnd, retentionPct: pct, notes: notes ?? c.notes,
    lines: rows.map(r => ({ contractLineId: r.contractLineId, cumulativeAmount: r.cumulative })),
  })
  const call = async (fn: () => Promise<unknown>, ok: string, close = false) => {
    setBusy(true); setErr('')
    try { await fn(); toast.success(ok); setTyped({}); setRetention(null); setPeriodEnd(null); setNotes(null); qc.invalidateQueries({ queryKey: ['pm-claim', claimId] }); qc.invalidateQueries({ queryKey: ['pm-claims', projectId] }); if (close) onClose() }
    catch (e) { setErr(await fail(e, 'That did not work')) }
    finally { setBusy(false) }
  }
  const save = () => call(() => apiClient.put(`/api/v1/projects/${projectId}/claims/${claimId}`, body()), 'Claim saved')
  const submit = async () => {
    if (!(await ask({ title: 'Submit claim', message: `Submit claim ${c.claimNumber} asking for ${money(t.due, 2)} (before VAT)? It cannot be changed afterwards.`, confirmLabel: 'Submit' }))) return
    await call(async () => {
      if (dirty) await apiClient.put(`/api/v1/projects/${projectId}/claims/${claimId}`, body())
      await apiClient.post(`/api/v1/projects/${projectId}/claims/${claimId}/submit`)
    }, 'Claim submitted')
  }
  const cancel = async () => {
    if (await ask({ title: 'Cancel claim', message: `Cancel claim ${c.claimNumber}? Only the latest claim can be cancelled.`, confirmLabel: 'Cancel claim', danger: true }))
      call(() => apiClient.post(`/api/v1/projects/${projectId}/claims/${claimId}/cancel`), 'Claim cancelled', true)
  }

  return (
    <Dialog title={<>Claim {c.claimNumber} <Pill tone={TONE[c.status]}>{c.status === 'DRAFT' ? 'Draft' : c.status === 'SUBMITTED' ? 'Submitted' : 'Cancelled'}</Pill></>} width={860} onClose={onClose}
      footer={<>
        {canWrite && c.status !== 'CANCELLED' && <Btn kind="danger" onClick={cancel} disabled={busy}>Cancel claim</Btn>}
        <Btn onClick={onClose}>Close</Btn>
        {editable && <Btn onClick={save} disabled={busy || !dirty || problems.length > 0}>Save</Btn>}
        {editable && <Btn kind="primary" onClick={submit} disabled={busy || problems.length > 0}>Submit</Btn>}
      </>}>
      <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 12 }}>
        <Field label="Period end"><input style={inp} type="date" disabled={!editable} value={periodEnd ?? c.periodEnd} onChange={e => setPeriodEnd(e.target.value)} /></Field>
        <Field label="Retention %"><input style={inp} type="number" min="0" max="100" step="0.01" disabled={!editable} value={retention ?? String(c.retentionPct)} onChange={e => setRetention(e.target.value)} /></Field>
      </div>
      <div style={{ overflowX: 'auto' }}>
        <table style={{ width: '100%', borderCollapse: 'collapse', marginBottom: 12 }}>
          <thead><tr><th style={th}>#</th><th style={th}>Description</th><th style={{ ...th, textAlign: 'right' }}>Contract</th><th style={{ ...th, textAlign: 'right' }}>Previous</th><th style={{ ...th, textAlign: 'right' }}>Complete to date</th><th style={{ ...th, textAlign: 'right' }}>This period</th><th style={{ ...th, textAlign: 'right' }}>%</th></tr></thead>
          <tbody>
            {rows.map((r, i) => {
              const l = d.lines[i]
              const this_ = (Number.isFinite(r.cumulative) ? r.cumulative : 0) - r.previousCumulative
              return (
                <tr key={r.contractLineId}>
                  <td style={td}>{r.lineNumber}</td><td style={td}>{r.description}</td>
                  <td style={{ ...td, textAlign: 'right' }}>{money(r.contractAmount, 2)}</td>
                  <td style={{ ...td, textAlign: 'right' }}>{money(r.previousCumulative, 2)}</td>
                  <td style={{ ...td, textAlign: 'right', width: 150 }}>
                    {editable
                      ? <input aria-label={`Complete to date, line ${r.lineNumber}`} style={{ ...inp, textAlign: 'right' }} type="number" min="0" step="0.01"
                          value={typed[r.contractLineId] ?? String(l.cumulative)} onChange={e => setTyped({ ...typed, [r.contractLineId]: e.target.value })} />
                      : money(r.cumulative, 2)}
                  </td>
                  <td style={{ ...td, textAlign: 'right' }}>{money(this_, 2)}</td>
                  <td style={{ ...td, textAlign: 'right' }}>{r.contractAmount ? Math.round((r.cumulative / r.contractAmount) * 1000) / 10 : 0}</td>
                </tr>
              )
            })}
          </tbody>
        </table>
      </div>
      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(4, 1fr)', gap: 10, marginBottom: 12 }}>
        <Totals label="Gross to date" value={t.gross} />
        <Totals label={`Retention (${pct}%)`} value={-t.retention} />
        <Totals label="Net to date" value={t.net} />
        <Totals label="This claim (before VAT)" value={t.due} strong />
      </div>
      <Field label="Notes"><textarea style={{ ...inp, minHeight: 56 }} disabled={!editable} value={notes ?? c.notes ?? ''} onChange={e => setNotes(e.target.value)} /></Field>
      {problems.length > 0 && <ErrorLine text={problems.join('; ')} />}
      {err && <ErrorLine text={err} />}
      {dialog}
    </Dialog>
  )
}

function Totals({ label, value, strong }: { label: string; value: number; strong?: boolean }) {
  return (
    <div style={{ border: '1px solid var(--hf-border)', borderRadius: 10, padding: '8px 10px' }}>
      <div style={muted}>{label}</div>
      <div style={{ fontSize: strong ? 17 : 15, fontWeight: strong ? 800 : 600 }}>{money(value, 2)}</div>
    </div>
  )
}
