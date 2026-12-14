// src/pages/projects/tabs/SubcontractsTab.tsx
// Subcontracts: packages (parts of the work to sublet, paid from a budget line) and subcontract orders (a package awarded to one
// supplier). Issuing an order commits its amount on the project; a supplier whose required documents are missing or expired needs
// a logged reason to proceed. Claims from the subcontractor, retention held and payment come in the next steps.
import { useState } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { apiClient } from '../../../api/client'
import { usePermission } from '../../../hooks/usePermission'
import { toast } from '../../../store/toast.store'
import { useConfirm } from '../useConfirm'
import { SubcontractClaimDialog } from './SubcontractClaimDialog'
import { CLAIM_TONE, type SubClaim } from './subcontractTypes'
import { Btn, Dialog, Empty, ErrorLine, Field, Pill, ReasonDialog, SectionTitle, card, day, fail, inp, list, money, muted, one, td, th } from './pmKit'

interface Pkg { id: string; packageNumber: number; name: string; scope: string | null; budgetLineId: string | null; budgetAmount: number; status: 'OPEN' | 'AWARDED' | 'CLOSED'; orderedAmount: number }
interface Order {
  id: string; packageId: string; packageName: string | null; orderNumber: number; label: string; supplierId: string; supplierName: string
  amount: number; retentionPct: number; startDate: string | null; endDate: string | null; status: 'DRAFT' | 'ISSUED' | 'COMPLETE' | 'CANCELLED'
  committed: number; complianceOverrideReason: string | null; overrideByName: string | null; issuedAt: string | null
}
interface OrderDetail { order: Order; lines: { id: string; lineNumber: number; description: string; amount: number }[]; compliance: { overall: string; problems: string[]; blocked: boolean } }
interface Retention { held: number; released: number; available: number; releases: { id: string; releaseNumber: number; amount: number; releaseDate: string; reason: string; billNumber: string | null }[] }
interface BudgetLine { id: string; category: string; description: string }
interface Supplier { id: string; name: string }
interface Draft { id: string | null; packageId: string; supplierId: string; retentionPct: string; startDate: string; endDate: string; lines: { description: string; amount: string }[] }

const TONE = { DRAFT: 'warning', ISSUED: 'info', COMPLETE: 'success', CANCELLED: 'neutral', OPEN: 'warning', AWARDED: 'info', CLOSED: 'neutral' } as const
const COMPLIANCE_TONE: Record<string, 'success' | 'warning' | 'danger' | 'neutral'> = { COMPLIANT: 'success', EXPIRING: 'warning', NON_COMPLIANT: 'danger', NOT_REQUIRED: 'neutral' }
const nice = (s: string) => s.charAt(0) + s.slice(1).toLowerCase().replace(/_/g, ' ')

export function SubcontractsTab({ projectId }: { projectId: string }) {
  const qc = useQueryClient()
  const canCost = usePermission('PM_COST_READ')
  const canWrite = usePermission('PM_WRITE') && canCost
  const canApprove = usePermission('PM_APPROVE') && canCost
  const { ask, dialog } = useConfirm()
  const base = `/api/v1/projects/${projectId}/subcontracts`
  const [pkgForm, setPkgForm] = useState<{ id: string | null; name: string; scope: string; budgetLineId: string; budgetAmount: string } | null>(null)
  const [draft, setDraft] = useState<Draft | null>(null)
  const [openId, setOpenId] = useState<string | null>(null)
  const [claimId, setClaimId] = useState<string | null>(null)
  const [newClaim, setNewClaim] = useState<{ orderId: string; periodEnd: string } | null>(null)
  const [err, setErr] = useState('')

  const pkgQ = useQuery<Pkg[]>({ queryKey: ['pm-sub-packages', projectId], enabled: canCost, queryFn: async () => list<Pkg>(await apiClient.get(`${base}/packages`)) })
  const ordQ = useQuery<Order[]>({ queryKey: ['pm-sub-orders', projectId], enabled: canCost, queryFn: async () => list<Order>(await apiClient.get(`${base}/orders`)) })
  const lineQ = useQuery<BudgetLine[]>({ queryKey: ['pm-sub-budget-lines', projectId], enabled: canCost && !!pkgForm,
    queryFn: async () => list<BudgetLine>(await apiClient.get(`/api/v1/projects/${projectId}/budget`)) })
  const claimQ = useQuery<SubClaim[]>({ queryKey: ['pm-sub-claims', projectId], enabled: canCost, queryFn: async () => list<SubClaim>(await apiClient.get(`${base}/claims`)) })
  const supQ = useQuery<Supplier[]>({ queryKey: ['pm-sub-suppliers', projectId], enabled: canCost && !!draft,
    queryFn: async () => list<Supplier>(await apiClient.get(`${base}/suppliers`)) })
  const refresh = () => { qc.invalidateQueries({ queryKey: ['pm-sub-packages', projectId] }); qc.invalidateQueries({ queryKey: ['pm-sub-orders', projectId] }) }

  if (!canCost) return <Empty>Subcontracts show contract amounts, so they are only for people who may see project costs.</Empty>

  const packages = pkgQ.data ?? []
  const orders = ordQ.data ?? []

  const savePackage = async () => {
    if (!pkgForm) return
    const budget = pkgForm.budgetAmount.trim() === '' ? 0 : Number(pkgForm.budgetAmount)
    if (!pkgForm.name.trim() || !Number.isFinite(budget) || budget < 0) { setErr('Give the package a name and a budget of zero or more'); return }
    setErr('')
    const body = { name: pkgForm.name.trim(), scope: pkgForm.scope || null, budgetLineId: pkgForm.budgetLineId || null, budgetAmount: budget }
    try {
      if (pkgForm.id) await apiClient.put(`${base}/packages/${pkgForm.id}`, body); else await apiClient.post(`${base}/packages`, body)
      setPkgForm(null); refresh()
    } catch (e) { setErr(await fail(e, 'Could not save the package')) }
  }

  const closePackage = async (p: Pkg) => {
    if (!(await ask({ title: 'Close package', message: `Close "${p.name}"? No more orders can be added to it.`, confirmLabel: 'Close package' }))) return
    try { await apiClient.post(`${base}/packages/${p.id}/close`); toast.success('Package closed'); refresh() } catch (e) { setErr(await fail(e, 'Could not close the package')) }
  }

  const saveOrder = async () => {
    if (!draft) return
    const lines = draft.lines.filter(l => l.description.trim() || l.amount.trim()).map(l => ({ description: l.description.trim(), amount: Number(l.amount) }))
    const pct = draft.retentionPct.trim() === '' ? null : Number(draft.retentionPct)
    if (!draft.packageId || !draft.supplierId) { setErr('Choose the package and the supplier'); return }
    if (lines.length === 0 || lines.some(l => !l.description || !Number.isFinite(l.amount) || l.amount < 0)) { setErr('Every line needs a description and an amount of zero or more'); return }
    setErr('')
    const body = { packageId: draft.packageId, supplierId: draft.supplierId, retentionPct: pct, startDate: draft.startDate || null, endDate: draft.endDate || null, lines }
    try {
      const r = draft.id ? await apiClient.put(`${base}/orders/${draft.id}`, body) : await apiClient.post(`${base}/orders`, body)
      setDraft(null); refresh(); setOpenId(one<OrderDetail>(r).order.id)
    } catch (e) { setErr(await fail(e, 'Could not save the order')) }
  }

  const startClaim = async () => {
    if (!newClaim) return
    if (!newClaim.orderId || !newClaim.periodEnd) { setErr('Choose the order and the period end'); return }
    try {
      const r = one<{ claim: SubClaim }>(await apiClient.post(`${base}/claims`, newClaim))
      setNewClaim(null); setErr(''); qc.invalidateQueries({ queryKey: ['pm-sub-claims', projectId] }); setClaimId(r.claim.id)
    } catch (e) { setErr(await fail(e, 'Could not start the claim')) }
  }
  const claims = claimQ.data ?? []
  const issued = orders.filter(o => o.status === 'ISSUED')
  const total = orders.filter(o => o.status !== 'CANCELLED').reduce((s, o) => s + o.amount, 0)

  return (
    <div style={{ display: 'grid', gap: 18 }}>
      <div style={card}>
        <SectionTitle right={canWrite && <Btn small kind="primary" onClick={() => { setErr(''); setPkgForm({ id: null, name: '', scope: '', budgetLineId: '', budgetAmount: '' }) }}>New package</Btn>}>Packages</SectionTitle>
        {pkgQ.isLoading ? <div style={muted}>Loading…</div> : packages.length === 0 ? <Empty>No packages yet. A package is a part of the work you sublet, such as electrical or roofing.</Empty> : (
          <table style={{ width: '100%', borderCollapse: 'collapse' }}>
            <thead><tr><th style={th}>#</th><th style={th}>Package</th><th style={th}>Status</th><th style={{ ...th, textAlign: 'right' }}>Budget</th><th style={{ ...th, textAlign: 'right' }}>Ordered</th><th style={th} /></tr></thead>
            <tbody>
              {packages.map(p => (
                <tr key={p.id}>
                  <td style={td}>{p.packageNumber}</td>
                  <td style={td}><div style={{ fontWeight: 600 }}>{p.name}</div>{p.scope && <div style={muted}>{p.scope}</div>}{!p.budgetLineId && <div style={{ ...muted, color: 'var(--hf-warning-text)' }}>No budget line chosen yet</div>}</td>
                  <td style={td}><Pill tone={TONE[p.status]}>{nice(p.status)}</Pill></td>
                  <td style={{ ...td, textAlign: 'right' }}>{money(p.budgetAmount, 2)}</td>
                  <td style={{ ...td, textAlign: 'right', color: p.orderedAmount > p.budgetAmount && p.budgetAmount > 0 ? 'var(--hf-danger-text)' : undefined }}>{money(p.orderedAmount, 2)}</td>
                  <td style={{ ...td, textAlign: 'right', whiteSpace: 'nowrap' }}>
                    {canWrite && p.status !== 'CLOSED' && <>
                      <Btn small kind="ghost" onClick={() => { setErr(''); setPkgForm({ id: p.id, name: p.name, scope: p.scope ?? '', budgetLineId: p.budgetLineId ?? '', budgetAmount: String(p.budgetAmount) }) }}>Edit</Btn>
                      <Btn small kind="ghost" onClick={() => closePackage(p)}>Close</Btn>
                    </>}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </div>

      <div style={card}>
        <SectionTitle right={canWrite && packages.some(p => p.status !== 'CLOSED') && (
          <Btn small kind="primary" onClick={() => { setErr(''); setDraft({ id: null, packageId: packages.find(p => p.status !== 'CLOSED')!.id, supplierId: '', retentionPct: '', startDate: '', endDate: '', lines: [{ description: '', amount: '' }] }) }}>New subcontract order</Btn>
        )}>Subcontract orders</SectionTitle>
        {ordQ.isLoading ? <div style={muted}>Loading…</div> : orders.length === 0 ? <Empty>No subcontract orders yet.</Empty> : (
          <table style={{ width: '100%', borderCollapse: 'collapse' }}>
            <thead><tr><th style={th}>Order</th><th style={th}>Supplier</th><th style={th}>Package</th><th style={th}>Status</th><th style={{ ...th, textAlign: 'right' }}>Amount (ex VAT)</th><th style={{ ...th, textAlign: 'right' }}>Retention</th></tr></thead>
            <tbody>
              {orders.map(o => (
                <tr key={o.id} onClick={() => setOpenId(o.id)} style={{ cursor: 'pointer' }}>
                  <td style={{ ...td, fontWeight: 600 }}>{o.label}</td><td style={td}>{o.supplierName}</td><td style={td}>{o.packageName}</td>
                  <td style={td}><Pill tone={TONE[o.status]}>{nice(o.status)}</Pill>{o.complianceOverrideReason && <> <Pill tone="warning">Override</Pill></>}</td>
                  <td style={{ ...td, textAlign: 'right' }}>{money(o.amount, 2)}</td><td style={{ ...td, textAlign: 'right' }}>{o.retentionPct}%</td>
                </tr>
              ))}
              <tr><td style={td} colSpan={4}><strong>Total ordered</strong></td><td style={{ ...td, textAlign: 'right', fontWeight: 700 }}>{money(total, 2)}</td><td style={td} /></tr>
            </tbody>
          </table>
        )}
        {err && !pkgForm && !draft && !openId && <ErrorLine text={err} />}
      </div>

      <div style={card}>
        <SectionTitle right={canWrite && issued.length > 0 && <Btn small kind="primary" onClick={() => { setErr(''); setNewClaim({ orderId: issued[0].id, periodEnd: new Date().toISOString().slice(0, 10) }) }}>Record a claim</Btn>}>Subcontractor claims</SectionTitle>
        {claimQ.isLoading ? <div style={muted}>Loading…</div> : claims.length === 0 ? <Empty>No claims yet. Record one when a subcontractor claims for work done on an issued order.</Empty> : (
          <table style={{ width: '100%', borderCollapse: 'collapse' }}>
            <thead><tr><th style={th}>Claim</th><th style={th}>Supplier</th><th style={th}>Period end</th><th style={th}>Status</th><th style={{ ...th, textAlign: 'right' }}>Certified to date</th><th style={{ ...th, textAlign: 'right' }}>Retention</th><th style={{ ...th, textAlign: 'right' }}>Due</th></tr></thead>
            <tbody>
              {claims.map(c => (
                <tr key={c.id} onClick={() => setClaimId(c.id)} style={{ cursor: 'pointer' }}>
                  <td style={{ ...td, fontWeight: 600 }}>{c.label}</td><td style={td}>{c.supplierName}</td><td style={td}>{day(c.periodEnd)}</td>
                  <td style={td}><Pill tone={CLAIM_TONE[c.status]}>{nice(c.status)}</Pill></td>
                  <td style={{ ...td, textAlign: 'right' }}>{money(c.gross, 2)}</td><td style={{ ...td, textAlign: 'right' }}>{money(c.retention, 2)}</td><td style={{ ...td, textAlign: 'right' }}>{money(c.due, 2)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
        {err && !pkgForm && !draft && !openId && !newClaim && !claimId && <ErrorLine text={err} />}
      </div>

      {newClaim && (
        <Dialog title="Record a subcontractor claim" onClose={() => setNewClaim(null)}
          footer={<><Btn onClick={() => setNewClaim(null)}>Cancel</Btn><Btn kind="primary" onClick={startClaim}>Start claim</Btn></>}>
          <Field label="Order">
            <select aria-label="Order" style={inp} value={newClaim.orderId} onChange={e => setNewClaim({ ...newClaim, orderId: e.target.value })}>
              {issued.map(o => <option key={o.id} value={o.id}>{o.label} — {o.supplierName}</option>)}
            </select>
          </Field>
          <Field label="Period ending"><input style={inp} type="date" value={newClaim.periodEnd} onChange={e => setNewClaim({ ...newClaim, periodEnd: e.target.value })} /></Field>
          {err && <ErrorLine text={err} />}
        </Dialog>
      )}
      {claimId && <SubcontractClaimDialog base={base} claimId={claimId} canWrite={canWrite} canApprove={canApprove}
        onClose={() => { setClaimId(null); refresh(); qc.invalidateQueries({ queryKey: ['pm-sub-claims', projectId] }) }} />}

      {pkgForm && (
        <Dialog title={pkgForm.id ? 'Edit package' : 'New package'} onClose={() => setPkgForm(null)}
          footer={<><Btn onClick={() => setPkgForm(null)}>Cancel</Btn><Btn kind="primary" onClick={savePackage}>Save</Btn></>}>
          <Field label="Name"><input style={inp} value={pkgForm.name} maxLength={200} onChange={e => setPkgForm({ ...pkgForm, name: e.target.value })} /></Field>
          <Field label="Scope (optional)"><textarea style={{ ...inp, minHeight: 60 }} value={pkgForm.scope} onChange={e => setPkgForm({ ...pkgForm, scope: e.target.value })} /></Field>
          <Field label="Paid from budget line" hint="The cost reaches this line when orders are issued.">
            <select aria-label="Paid from budget line" style={inp} value={pkgForm.budgetLineId} onChange={e => setPkgForm({ ...pkgForm, budgetLineId: e.target.value })}>
              <option value="">Choose a line</option>
              {(lineQ.data ?? []).map(l => <option key={l.id} value={l.id}>{l.category} — {l.description}</option>)}
            </select>
          </Field>
          <Field label="Package budget (R, excluding VAT)"><input style={inp} type="number" min="0" step="0.01" value={pkgForm.budgetAmount} onChange={e => setPkgForm({ ...pkgForm, budgetAmount: e.target.value })} /></Field>
          {err && <ErrorLine text={err} />}
        </Dialog>
      )}

      {draft && (
        <Dialog title={draft.id ? 'Edit subcontract order' : 'New subcontract order'} width={720} onClose={() => setDraft(null)}
          footer={<><Btn onClick={() => setDraft(null)}>Cancel</Btn><Btn kind="primary" onClick={saveOrder}>Save draft</Btn></>}>
          <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 12 }}>
            <Field label="Package">
              <select aria-label="Package" style={inp} value={draft.packageId} onChange={e => setDraft({ ...draft, packageId: e.target.value })}>
                {packages.filter(p => p.status !== 'CLOSED').map(p => <option key={p.id} value={p.id}>{p.packageNumber}. {p.name}</option>)}
              </select>
            </Field>
            <Field label="Subcontractor (supplier)">
              <select aria-label="Subcontractor" style={inp} value={draft.supplierId} onChange={e => setDraft({ ...draft, supplierId: e.target.value })}>
                <option value="">Choose a supplier</option>
                {(supQ.data ?? []).map(s => <option key={s.id} value={s.id}>{s.name}</option>)}
              </select>
            </Field>
            <Field label="Start date"><input style={inp} type="date" value={draft.startDate} onChange={e => setDraft({ ...draft, startDate: e.target.value })} /></Field>
            <Field label="End date"><input style={inp} type="date" value={draft.endDate} onChange={e => setDraft({ ...draft, endDate: e.target.value })} /></Field>
            <Field label="Retention %"><input style={inp} type="number" min="0" max="100" step="0.01" value={draft.retentionPct} onChange={e => setDraft({ ...draft, retentionPct: e.target.value })} /></Field>
          </div>
          <div style={{ ...muted, fontWeight: 700, margin: '6px 0' }}>Lines (amounts excluding VAT)</div>
          {draft.lines.map((l, i) => (
            <div key={i} style={{ display: 'grid', gridTemplateColumns: '1fr 160px 32px', gap: 8, marginBottom: 6 }}>
              <input aria-label={`Line ${i + 1} description`} style={inp} placeholder="Description" value={l.description} onChange={e => setDraft({ ...draft, lines: draft.lines.map((x, j) => j === i ? { ...x, description: e.target.value } : x) })} />
              <input aria-label={`Line ${i + 1} amount`} style={{ ...inp, textAlign: 'right' }} type="number" min="0" step="0.01" placeholder="0.00" value={l.amount} onChange={e => setDraft({ ...draft, lines: draft.lines.map((x, j) => j === i ? { ...x, amount: e.target.value } : x) })} />
              <Btn small kind="ghost" title="Remove line" disabled={draft.lines.length === 1} onClick={() => setDraft({ ...draft, lines: draft.lines.filter((_, j) => j !== i) })}>×</Btn>
            </div>
          ))}
          <Btn small onClick={() => setDraft({ ...draft, lines: [...draft.lines, { description: '', amount: '' }] })}>Add line</Btn>
          <div style={{ textAlign: 'right', fontWeight: 700, marginTop: 8 }}>Total {money(draft.lines.reduce((s, l) => s + (Number(l.amount) || 0), 0), 2)}</div>
          {err && <ErrorLine text={err} />}
        </Dialog>
      )}

      {openId && <OrderDialog base={base} orderId={openId} canWrite={canWrite} canApprove={canApprove}
        onEdit={d => { setOpenId(null); setErr(''); setDraft({ id: d.order.id, packageId: d.order.packageId, supplierId: d.order.supplierId, retentionPct: String(d.order.retentionPct),
          startDate: d.order.startDate ?? '', endDate: d.order.endDate ?? '', lines: d.lines.map(l => ({ description: l.description, amount: String(l.amount) })) }) }}
        onClose={() => { setOpenId(null); refresh() }} />}
      {dialog}
    </div>
  )
}

function OrderDialog({ base, orderId, canWrite, canApprove, onEdit, onClose }:
  { base: string; orderId: string; canWrite: boolean; canApprove: boolean; onEdit: (d: OrderDetail) => void; onClose: () => void }) {
  const qc = useQueryClient()
  const { ask, dialog } = useConfirm()
  const q = useQuery<OrderDetail>({ queryKey: ['pm-sub-order', orderId], queryFn: async () => one<OrderDetail>(await apiClient.get(`${base}/orders/${orderId}`)) })
  const [reasonOpen, setReasonOpen] = useState(false)
  const [err, setErr] = useState('')
  const [busy, setBusy] = useState(false)
  const [rel, setRel] = useState<{ amount: string; vat: string; reason: string } | null>(null)
  const d = q.data
  const live = d && (d.order.status === 'ISSUED' || d.order.status === 'COMPLETE')
  const retQ = useQuery<Retention>({ queryKey: ['pm-sub-retention', orderId], enabled: !!live,
    queryFn: async () => one<Retention>(await apiClient.get(`${base}/orders/${orderId}/retention`)) })
  if (!d) return <Dialog title="Subcontract order" onClose={onClose}><div style={muted}>{q.isError ? 'Could not load the order.' : 'Loading…'}</div></Dialog>

  const o = d.order
  const act = async (path: string, body: unknown, ok: string) => {
    setBusy(true); setErr('')
    try { await apiClient.post(`${base}/orders/${orderId}/${path}`, body); toast.success(ok); qc.invalidateQueries({ queryKey: ['pm-sub-order', orderId] }); qc.invalidateQueries({ queryKey: ['pm-sub-orders'] }); setReasonOpen(false) }
    catch (e) { setErr(await fail(e, 'That did not work')) }
    finally { setBusy(false) }
  }
  const issue = async () => {
    if (d.compliance.blocked) { setReasonOpen(true); return }
    if (await ask({ title: 'Issue order', message: `Award ${o.label} to ${o.supplierName} for ${money(o.amount, 2)} (ex VAT)? This commits the amount on the project.`, confirmLabel: 'Issue' })) act('issue', {}, 'Order issued')
  }
  const complete = async () => {
    if (await ask({ title: 'Mark complete', message: `Mark ${o.label} complete? Work not yet claimed is released from the commitment; retention not yet released stays committed. No more claims can be recorded.`, confirmLabel: 'Mark complete' })) act('complete', null, 'Order marked complete')
  }
  const cancel = async () => {
    if (await ask({ title: 'Cancel order', message: `Cancel ${o.label}? Its commitment on the project is released.`, confirmLabel: 'Cancel order', danger: true })) act('cancel', null, 'Order cancelled')
  }

  return (
    <Dialog title={<>{o.label} <Pill tone={TONE[o.status]}>{nice(o.status)}</Pill></>} width={720} onClose={onClose}
      footer={<>
        {canApprove && (o.status === 'DRAFT' || o.status === 'ISSUED') && <Btn kind="danger" onClick={cancel} disabled={busy}>Cancel order</Btn>}
        <Btn onClick={onClose}>Close</Btn>
        {canWrite && o.status === 'DRAFT' && <Btn onClick={() => onEdit(d)}>Edit</Btn>}
        {canApprove && o.status === 'ISSUED' && <Btn onClick={complete} disabled={busy}>Mark complete</Btn>}
        {canApprove && o.status === 'DRAFT' && <Btn kind="primary" onClick={issue} disabled={busy}>Issue order</Btn>}
      </>}>
      <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 8, marginBottom: 12 }}>
        <div><div style={muted}>Subcontractor</div><strong>{o.supplierName}</strong></div>
        <div><div style={muted}>Package</div><strong>{o.packageName}</strong></div>
        <div><div style={muted}>Dates</div>{day(o.startDate)} to {day(o.endDate)}</div>
        <div><div style={muted}>Retention held back</div>{o.retentionPct}%</div>
      </div>
      <div style={{ marginBottom: 12 }}>
        <span style={muted}>Supplier documents: </span>
        <Pill tone={COMPLIANCE_TONE[d.compliance.overall] ?? 'neutral'}>{nice(d.compliance.overall)}</Pill>
        {d.compliance.problems.length > 0 && <span style={{ ...muted, marginLeft: 8 }}>{d.compliance.problems.join(', ')}</span>}
        {o.complianceOverrideReason && <div style={{ ...muted, marginTop: 4 }}>Issued with an override by {o.overrideByName}: {o.complianceOverrideReason}</div>}
      </div>
      <table style={{ width: '100%', borderCollapse: 'collapse', marginBottom: 12 }}>
        <thead><tr><th style={th}>#</th><th style={th}>Description</th><th style={{ ...th, textAlign: 'right' }}>Amount</th></tr></thead>
        <tbody>
          {d.lines.map(l => <tr key={l.id}><td style={td}>{l.lineNumber}</td><td style={td}>{l.description}</td><td style={{ ...td, textAlign: 'right' }}>{money(l.amount, 2)}</td></tr>)}
          <tr><td style={td} /><td style={{ ...td, fontWeight: 700 }}>Total (ex VAT)</td><td style={{ ...td, textAlign: 'right', fontWeight: 700 }}>{money(o.amount, 2)}</td></tr>
        </tbody>
      </table>
      {o.status === 'ISSUED' && <div style={muted}>Committed on the project: {money(o.committed, 2)}</div>}
      {o.status === 'COMPLETE' && <div style={muted}>Complete. Still committed: {money(o.committed, 2)} (retention not yet released).</div>}
      {live && retQ.data && (
        <div style={{ marginTop: 14 }}>
          <div style={{ ...muted, fontWeight: 700, marginBottom: 6 }}>Retention</div>
          <div>Held to date {money(retQ.data.held, 2)} · released {money(retQ.data.released, 2)} · <strong>available {money(retQ.data.available, 2)}</strong></div>
          {retQ.data.releases.map(r => <div key={r.id} style={muted}>R{r.releaseNumber}: {money(r.amount, 2)} on {day(r.releaseDate)}, {r.reason}{r.billNumber ? ` (bill ${r.billNumber})` : ''}</div>)}
          {canApprove && retQ.data.available > 0 && <div style={{ marginTop: 6 }}><Btn small onClick={() => { setErr(''); setRel({ amount: String(retQ.data!.available), vat: '', reason: '' }) }}>Release retention</Btn></div>}
        </div>
      )}
      {rel && (
        <Dialog title="Release retention" onClose={() => setRel(null)}
          footer={<><Btn onClick={() => setRel(null)}>Cancel</Btn><Btn kind="primary" disabled={busy} onClick={async () => {
            const amount = Number(rel.amount); const vat = rel.vat.trim() === '' ? Math.round(amount * 15) / 100 : Number(rel.vat)
            if (!Number.isFinite(amount) || amount <= 0 || !Number.isFinite(vat) || !rel.reason.trim()) { setErr('Enter the amount, the VAT and the reason'); return }
            setBusy(true); setErr('')
            try { await apiClient.post(`${base}/orders/${orderId}/retention/release`, { amount, vatAmount: vat, reason: rel.reason.trim() }); toast.success('Draft bill created for the retention'); setRel(null)
              qc.invalidateQueries({ queryKey: ['pm-sub-retention', orderId] }); qc.invalidateQueries({ queryKey: ['pm-sub-orders'] }); qc.invalidateQueries({ queryKey: ['pm-sub-order', orderId] }) }
            catch (e) { setErr(await fail(e, 'Could not release the retention')) } finally { setBusy(false) }
          }}>Release</Btn></>}>
          <Field label="Amount to release (R, excluding VAT)"><input aria-label="Amount to release" style={inp} type="number" min="0" step="0.01" value={rel.amount} onChange={e => setRel({ ...rel, amount: e.target.value })} /></Field>
          <Field label="VAT (R)" hint="Left empty, 15% of the amount is used."><input aria-label="VAT" style={inp} type="number" min="0" step="0.01" value={rel.vat} onChange={e => setRel({ ...rel, vat: e.target.value })} /></Field>
          <Field label="Reason"><input aria-label="Reason" style={inp} maxLength={500} placeholder="e.g. Practical completion" value={rel.reason} onChange={e => setRel({ ...rel, reason: e.target.value })} /></Field>
          {err && <ErrorLine text={err} />}
        </Dialog>
      )}
      {err && <ErrorLine text={err} />}
      {reasonOpen && (
        <ReasonDialog title="Issue despite missing documents" label="Why is it safe to proceed?"
          intro={`${o.supplierName}: ${d.compliance.problems.join(', ') || 'required documents are missing or expired'}. The reason is recorded on the order.`}
          confirm="Issue anyway" onSubmit={async reason => {
            await apiClient.post(`${base}/orders/${orderId}/issue`, { overrideReason: reason })
            toast.success('Order issued'); qc.invalidateQueries({ queryKey: ['pm-sub-order', orderId] }); qc.invalidateQueries({ queryKey: ['pm-sub-orders'] })
          }} onClose={() => setReasonOpen(false)} />
      )}
      {dialog}
    </Dialog>
  )
}
