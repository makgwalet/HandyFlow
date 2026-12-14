// src/pages/projects/tabs/SubcontractClaimDialog.tsx
// One subcontractor claim: what they say is complete in total per order line, what we certify, and the figures that follow.
// Certify (PM_APPROVE) then "Create AP bill" makes a draft bill for the amount due, which AP approves in its own flow.
import { useState } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { apiClient } from '../../../api/client'
import { toast } from '../../../store/toast.store'
import { useConfirm } from '../useConfirm'
import { CLAIM_TONE, type SubClaim } from './subcontractTypes'
import { Btn, Dialog, ErrorLine, Field, Pill, ReasonDialog, day, fail, inp, money, muted, one, td, th } from './pmKit'

interface LineView { orderLineId: string; lineNumber: number; description: string; orderAmount: number; previousCertified: number; claimedCumulative: number; certifiedCumulative: number }
interface Contra { description: string; amount: string }
interface Detail { claim: SubClaim; contraCharges: { id: string; description: string; amount: number }[]; lines: LineView[]; compliance: { overall: string; problems: string[]; blocked: boolean } }


export function SubcontractClaimDialog({ base, claimId, canWrite, canApprove, onClose }:
  { base: string; claimId: string; canWrite: boolean; canApprove: boolean; onClose: () => void }) {
  const qc = useQueryClient()
  const { ask, dialog } = useConfirm()
  const q = useQuery<Detail>({ queryKey: ['pm-sub-claim', claimId], queryFn: async () => one<Detail>(await apiClient.get(`${base}/claims/${claimId}`)) })
  const [edits, setEdits] = useState<Record<string, { claimed: string; certified: string }>>({})
  const [contraEdit, setContraEdit] = useState<Contra[] | null>(null)
  const [periodEnd, setPeriodEnd] = useState<string | null>(null)
  const [vat, setVat] = useState<string | null>(null)
  const [reasonOpen, setReasonOpen] = useState(false)
  const [err, setErr] = useState('')
  const [busy, setBusy] = useState(false)
  const d = q.data
  if (!d) return <Dialog title="Subcontractor claim" onClose={onClose}><div style={muted}>{q.isError ? 'Could not load the claim.' : 'Loading…'}</div></Dialog>

  const c = d.claim
  const editable = c.status === 'DRAFT' && canWrite
  const val = (l: LineView) => edits[l.orderLineId] ?? { claimed: String(l.claimedCumulative), certified: String(l.certifiedCumulative) }
  const set = (l: LineView, patch: Partial<{ claimed: string; certified: string }>) => setEdits({ ...edits, [l.orderLineId]: { ...val(l), ...patch } })
  const contraRows: Contra[] = contraEdit ?? d.contraCharges.map(x => ({ description: x.description, amount: String(x.amount) }))
  const dirty = Object.keys(edits).length > 0 || periodEnd !== null || contraEdit !== null
  const refresh = () => { setEdits({}); setPeriodEnd(null); setContraEdit(null); qc.invalidateQueries({ queryKey: ['pm-sub-claim', claimId] }); qc.invalidateQueries({ queryKey: ['pm-sub-claims'] }); qc.invalidateQueries({ queryKey: ['pm-sub-orders'] }) }
  const vatDefault = (Math.round(c.payable * 15) / 100).toFixed(2)

  const run = async (fn: () => Promise<unknown>, ok: string) => {
    setBusy(true); setErr('')
    try { await fn(); toast.success(ok); refresh() } catch (e) { setErr(await fail(e, 'That did not work')) } finally { setBusy(false) }
  }
  const save = () => {
    const lines = d.lines.map(l => ({ orderLineId: l.orderLineId, claimedCumulative: Number(val(l).claimed), certifiedCumulative: Number(val(l).certified) }))
    if (lines.some(l => !Number.isFinite(l.claimedCumulative) || !Number.isFinite(l.certifiedCumulative))) { setErr('Enter a number on every line'); return Promise.resolve() }
    const contra = contraEdit === null ? undefined : contraEdit.filter(r => r.description.trim() || r.amount.trim()).map(r => ({ description: r.description.trim(), amount: Number(r.amount) }))
    if (contra && contra.some(r => !r.description || !Number.isFinite(r.amount) || r.amount <= 0)) { setErr('Every contra-charge needs a description and an amount above zero'); return Promise.resolve() }
    return run(() => apiClient.put(`${base}/claims/${claimId}`, { periodEnd: periodEnd ?? c.periodEnd, notes: c.notes, lines, contraCharges: contra }), 'Claim saved')
  }
  const certify = async () => {
    if (d.compliance.blocked) { setReasonOpen(true); return }
    if (await ask({ title: 'Certify claim', message: `Certify ${c.label}: ${money(c.gross, 2)} to date, ${money(c.due, 2)} due this time after ${money(c.retention, 2)} retention?`, confirmLabel: 'Certify' }))
      run(() => apiClient.post(`${base}/claims/${claimId}/certify`, {}), 'Claim certified')
  }
  const bill = async () => {
    const v = Number(vat ?? vatDefault)
    if (!Number.isFinite(v) || v < 0) { setErr('Enter the VAT amount'); return }
    if (await ask({ title: 'Create AP bill', message: `Create a draft AP bill for ${c.supplierName}: ${money(c.payable, 2)} plus VAT ${money(v, 2)}? The cost reaches the project when AP approves it.`, confirmLabel: 'Create bill' }))
      run(() => apiClient.post(`${base}/claims/${claimId}/bill`, { vatAmount: v }), 'Draft bill created')
  }
  const cancel = async () => {
    if (await ask({ title: 'Cancel claim', message: `Cancel ${c.label}?`, confirmLabel: 'Cancel claim', danger: true })) run(() => apiClient.post(`${base}/claims/${claimId}/cancel`), 'Claim cancelled')
  }

  return (
    <Dialog title={<>{c.label} <Pill tone={CLAIM_TONE[c.status]}>{c.status.charAt(0) + c.status.slice(1).toLowerCase()}</Pill></>} width={860} onClose={onClose}
      footer={<>
        {canApprove && (c.status === 'DRAFT' || c.status === 'CERTIFIED') && <Btn kind="danger" onClick={cancel} disabled={busy}>Cancel claim</Btn>}
        <Btn onClick={onClose}>Close</Btn>
        {editable && <Btn onClick={save} disabled={busy || !dirty}>Save</Btn>}
        {canApprove && c.status === 'DRAFT' && <Btn kind="primary" onClick={certify} disabled={busy || dirty}>Certify</Btn>}
        {canApprove && c.status === 'CERTIFIED' && <Btn kind="primary" onClick={bill} disabled={busy}>Create AP bill</Btn>}
      </>}>
      <div style={{ ...muted, marginBottom: 10 }}>{c.supplierName}. Amounts exclude VAT and are totals to date, not just this month.</div>
      <Field label="Period ending">
        <input style={{ ...inp, maxWidth: 200 }} type="date" disabled={!editable} value={periodEnd ?? c.periodEnd} onChange={e => setPeriodEnd(e.target.value)} />
      </Field>
      <table style={{ width: '100%', borderCollapse: 'collapse', margin: '10px 0' }}>
        <thead><tr><th style={th}>#</th><th style={th}>Description</th><th style={{ ...th, textAlign: 'right' }}>Order</th><th style={{ ...th, textAlign: 'right' }}>Certified before</th>
          <th style={{ ...th, textAlign: 'right' }}>Claimed to date</th><th style={{ ...th, textAlign: 'right' }}>Certified to date</th></tr></thead>
        <tbody>
          {d.lines.map(l => (
            <tr key={l.orderLineId}>
              <td style={td}>{l.lineNumber}</td><td style={td}>{l.description}</td>
              <td style={{ ...td, textAlign: 'right' }}>{money(l.orderAmount, 2)}</td><td style={{ ...td, textAlign: 'right' }}>{money(l.previousCertified, 2)}</td>
              <td style={{ ...td, textAlign: 'right' }}>{editable
                ? <input aria-label={`Line ${l.lineNumber} claimed`} style={{ ...inp, width: 120, textAlign: 'right' }} type="number" min="0" step="0.01" value={val(l).claimed} onChange={e => set(l, { claimed: e.target.value, certified: edits[l.orderLineId] ? val(l).certified : e.target.value })} />
                : money(l.claimedCumulative, 2)}</td>
              <td style={{ ...td, textAlign: 'right' }}>{editable
                ? <input aria-label={`Line ${l.lineNumber} certified`} style={{ ...inp, width: 120, textAlign: 'right' }} type="number" min="0" step="0.01" value={val(l).certified} onChange={e => set(l, { certified: e.target.value })} />
                : money(l.certifiedCumulative, 2)}</td>
            </tr>
          ))}
        </tbody>
      </table>
      <div style={{ display: 'grid', gridTemplateColumns: 'auto auto', justifyContent: 'end', gap: '4px 24px', textAlign: 'right' }}>
        <span style={muted}>Claimed to date</span><span>{money(c.claimedGross, 2)}</span>
        <span style={muted}>Certified to date</span><span>{money(c.gross, 2)}</span>
        <span style={muted}>Retention held back</span><span>− {money(c.retention, 2)}</span>
        <span style={muted}>Net to date</span><span>{money(c.net, 2)}</span>
        <span style={muted}>Paid on earlier claims</span><span>− {money(c.previousNet, 2)}</span>
        <span style={muted}>Due this claim</span><span>{money(c.due, 2)}</span>
        {c.contra > 0 && <><span style={muted}>Contra-charges</span><span>− {money(c.contra, 2)}</span></>}
        <strong>To pay (ex VAT)</strong><strong>{money(c.payable, 2)}</strong>
      </div>
      {(editable || contraRows.length > 0) && (
        <div style={{ marginTop: 12 }}>
          <div style={{ ...muted, fontWeight: 700, marginBottom: 6 }}>Contra-charges (deductions, excluding VAT)</div>
          {contraRows.map((r, i) => editable ? (
            <div key={i} style={{ display: 'grid', gridTemplateColumns: '1fr 140px 32px', gap: 8, marginBottom: 6 }}>
              <input aria-label={`Contra-charge ${i + 1} description`} style={inp} placeholder="e.g. Damage to tiling" value={r.description} onChange={e => setContraEdit(contraRows.map((x, j) => j === i ? { ...x, description: e.target.value } : x))} />
              <input aria-label={`Contra-charge ${i + 1} amount`} style={{ ...inp, textAlign: 'right' }} type="number" min="0" step="0.01" value={r.amount} onChange={e => setContraEdit(contraRows.map((x, j) => j === i ? { ...x, amount: e.target.value } : x))} />
              <Btn small kind="ghost" title="Remove" onClick={() => setContraEdit(contraRows.filter((_, j) => j !== i))}>×</Btn>
            </div>
          ) : <div key={i} style={{ display: 'flex', justifyContent: 'space-between' }}><span>{r.description}</span><span>{money(Number(r.amount), 2)}</span></div>)}
          {editable && <Btn small onClick={() => setContraEdit([...contraRows, { description: '', amount: '' }])}>Add contra-charge</Btn>}
        </div>
      )}
      {editable && dirty && <div style={{ ...muted, marginTop: 6 }}>Save to update the figures above before certifying.</div>}
      <div style={{ marginTop: 12 }}>
        {c.status === 'CERTIFIED' && canApprove && (
          <Field label="VAT on this claim (R)" hint="15% of the amount due is filled in; change it if the invoice differs.">
            <input aria-label="VAT amount" style={{ ...inp, maxWidth: 180 }} type="number" min="0" step="0.01" value={vat ?? vatDefault} onChange={e => setVat(e.target.value)} />
          </Field>
        )}
        {c.certifiedByName && <div style={muted}>Certified by {c.certifiedByName}{c.complianceOverrideReason ? `, despite missing documents: ${c.complianceOverrideReason}` : ''}.</div>}
        {c.status === 'BILLED' && <div style={muted}>Draft bill {c.billNumber} created in Accounts payable{c.vatAmount != null ? ` (VAT ${money(c.vatAmount, 2)})` : ''}. Period ended {day(c.periodEnd)}.</div>}
        {d.compliance.blocked && c.status === 'DRAFT' && <div style={{ ...muted, color: 'var(--hf-warning-text)' }}>Supplier documents: {d.compliance.problems.join(', ')}. A reason is needed to certify.</div>}
      </div>
      {err && <ErrorLine text={err} />}
      {reasonOpen && (
        <ReasonDialog title="Certify despite missing documents" label="Why is it safe to proceed?" confirm="Certify anyway"
          intro={`${c.supplierName}: ${d.compliance.problems.join(', ') || 'required documents are missing or expired'}. The reason is recorded on the claim.`}
          onSubmit={async reason => { await apiClient.post(`${base}/claims/${claimId}/certify`, { overrideReason: reason }); toast.success('Claim certified'); refresh() }}
          onClose={() => setReasonOpen(false)} />
      )}
      {dialog}
    </Dialog>
  )
}
