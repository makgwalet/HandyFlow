// src/pages/taxyears/AdminTaxYearsPage.tsx
// Enter the statutory figures of a tax year, and approve them as a second person. Payroll never uses a draft.
import { useState } from 'react'
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query'
import { adminApi } from '../../api/client'
import { authStore } from '../../store/auth'
import {
  approveBlock, blankForm, fromDraft, latestApproved, startingPoint, toRequest, yearToEnter,
  type BracketForm, type TaxYear, type TaxYearForm,
} from './taxYears.logic'

const unwrap = (r: any) => r.data?.data ?? r.data
const errText = (e: any, fallback: string) => e?.response?.data?.message ?? fallback
const fmtDate = (d: string | null) => d ? new Date(d).toLocaleDateString('en-ZA', { day: 'numeric', month: 'short', year: 'numeric' }) : '—'

const card: React.CSSProperties = { background: '#1A202C', border: '1px solid #2D3748', borderRadius: 10, padding: 16, marginBottom: 14, color: '#E2E8F0' }
const inp: React.CSSProperties = { width: '100%', padding: '8px 10px', border: '1.5px solid #2D3748', borderRadius: 8, fontSize: 13, background: '#171923', color: '#F7FAFC', boxSizing: 'border-box' }
const lbl: React.CSSProperties = { display: 'block', fontSize: 11, fontWeight: 700, color: '#A0AEC0', marginBottom: 4, textTransform: 'uppercase', letterSpacing: '0.05em' }
const btn: React.CSSProperties = { padding: '8px 14px', border: 'none', borderRadius: 8, background: '#2563EB', color: '#fff', fontSize: 13, fontWeight: 600, cursor: 'pointer' }
const btnQuiet: React.CSSProperties = { ...btn, background: '#2D3748', color: '#E2E8F0' }

const FIGURES: { key: keyof TaxYearForm; label: string; hint?: string }[] = [
  { key: 'primaryRebate', label: 'Primary rebate (R)' }, { key: 'secondaryRebate', label: 'Secondary rebate (R)' }, { key: 'tertiaryRebate', label: 'Tertiary rebate (R)' },
  { key: 'uifMonthlyCeiling', label: 'UIF monthly ceiling (R)' }, { key: 'uifRateEmployee', label: 'Employee UIF rate', hint: 'fraction: 1% is 0.01' },
  { key: 'uifRateEmployer', label: 'Employer UIF rate', hint: 'fraction: 1% is 0.01' }, { key: 'sdlRate', label: 'SDL rate', hint: 'fraction: 1% is 0.01' },
  { key: 'sdlThreshold', label: 'SDL annual threshold (R)' }, { key: 'retirementCapAmount', label: 'Retirement deduction cap (R)' },
  { key: 'retirementCapPct', label: 'Retirement cap percentage', hint: 'fraction: 27.5% is 0.275' }, { key: 'travelTaxablePct', label: 'Taxable share of travel allowance', hint: 'fraction: 80% is 0.8' },
  { key: 'mtcTaxpayer', label: 'Medical credit: member (R/month)' }, { key: 'mtcFirstDependant', label: 'Medical credit: first dependant (R/month)' },
  { key: 'mtcAdditional', label: 'Medical credit: each further dependant (R/month)' },
]

function YearForm({ initial, prefilled, onSaved, onCancel }: { initial: TaxYearForm; prefilled: boolean; onSaved: () => void; onCancel: () => void }) {
  const [f, setF] = useState<TaxYearForm>(initial)
  const [errors, setErrors] = useState<string[]>([])
  const save = useMutation({
    mutationFn: (body: Record<string, unknown>) => adminApi.put('/hr/tax-years', body),
    onSuccess: onSaved,
    onError: (e: any) => setErrors([errText(e, 'The draft could not be saved.')]),
  })
  const setBracket = (i: number, k: keyof BracketForm, v: string) => setF(x => ({ ...x, brackets: x.brackets.map((b, j) => j === i ? { ...b, [k]: v } : b) }))
  const submit = () => {
    const p = toRequest(f)
    if (!p.ok) { setErrors(p.errors); return }
    setErrors([]); save.mutate(p.request)
  }
  return (
    <div style={card}>
      <h3 style={{ margin: '0 0 6px', fontSize: 15 }}>Enter a tax year</h3>
      {prefilled && <p role="note" style={{ margin: '0 0 12px', fontSize: 12, color: '#F6AD55' }}>
        These figures are copied from the last approved year so you can see the layout. They are not the new year's figures until you have checked every one against SARS.</p>}
      <div style={{ maxWidth: 160, marginBottom: 12 }}>
        <label style={lbl} htmlFor="ty-year">Tax year (the year it ends)</label>
        <input id="ty-year" style={inp} value={f.taxYear} onChange={e => setF({ ...f, taxYear: e.target.value })} />
      </div>
      <div style={lbl}>Tax brackets (annual income, rand; rate as a percentage, 18% is 18)</div>
      {f.brackets.map((b, i) => (
        <div key={i} style={{ display: 'grid', gridTemplateColumns: 'repeat(4, 1fr) auto', gap: 8, marginBottom: 6 }}>
          <input aria-label={`Bracket ${i + 1} from`} placeholder="From" style={inp} value={b.from} onChange={e => setBracket(i, 'from', e.target.value)} />
          <input aria-label={`Bracket ${i + 1} to`} placeholder="To (blank for the last)" style={inp} value={b.to} onChange={e => setBracket(i, 'to', e.target.value)} />
          <input aria-label={`Bracket ${i + 1} base tax`} placeholder="Base tax" style={inp} value={b.baseTax} onChange={e => setBracket(i, 'baseTax', e.target.value)} />
          <input aria-label={`Bracket ${i + 1} rate`} placeholder="Rate %" style={inp} value={b.ratePercent} onChange={e => setBracket(i, 'ratePercent', e.target.value)} />
          <button type="button" style={btnQuiet} aria-label={`Remove bracket ${i + 1}`} disabled={f.brackets.length === 1}
            onClick={() => setF(x => ({ ...x, brackets: x.brackets.filter((_, j) => j !== i) }))}>Remove</button>
        </div>
      ))}
      <button type="button" style={{ ...btnQuiet, marginBottom: 14 }} onClick={() => setF(x => ({ ...x, brackets: [...x.brackets, { from: x.brackets[x.brackets.length - 1]?.to ?? '', to: '', baseTax: '', ratePercent: '' }] }))}>Add bracket</button>
      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(3, 1fr)', gap: 10, marginBottom: 12 }}>
        {FIGURES.map(x => (
          <div key={x.key}>
            <label style={lbl} htmlFor={`ty-${x.key}`}>{x.label}</label>
            <input id={`ty-${x.key}`} style={inp} value={f[x.key] as string} onChange={e => setF({ ...f, [x.key]: e.target.value })} />
            {x.hint && <div style={{ fontSize: 11, color: '#718096' }}>{x.hint}</div>}
          </div>
        ))}
      </div>
      <label style={lbl} htmlFor="ty-source">Where the figures came from</label>
      <textarea id="ty-source" style={{ ...inp, minHeight: 60 }} value={f.sourceNote} placeholder="The SARS pages used and the date each was read"
        onChange={e => setF({ ...f, sourceNote: e.target.value })} />
      {errors.length > 0 && <ul role="alert" style={{ color: '#FC8181', fontSize: 13, margin: '10px 0 0 18px', padding: 0 }}>{errors.map((m, i) => <li key={i}>{m}</li>)}</ul>}
      <div style={{ display: 'flex', gap: 8, marginTop: 14 }}>
        <button type="button" style={btn} disabled={save.isPending} onClick={submit}>Save as draft</button>
        <button type="button" style={btnQuiet} onClick={onCancel}>Cancel</button>
      </div>
    </div>
  )
}

function YearCard({ y, me, onEdit, onChanged }: { y: TaxYear; me: string | undefined; onEdit: (y: TaxYear) => void; onChanged: () => void }) {
  const [note, setNote] = useState('')
  const [error, setError] = useState('')
  const block = approveBlock(y, me)
  const approve = useMutation({
    mutationFn: () => adminApi.post(`/hr/tax-years/${y.taxYear}/approve`, { note }),
    onSuccess: () => { setError(''); onChanged() }, onError: (e: any) => setError(errText(e, 'The year could not be approved.')),
  })
  const discard = useMutation({
    mutationFn: () => adminApi.delete(`/hr/tax-years/${y.taxYear}`),
    onSuccess: () => { setError(''); onChanged() }, onError: (e: any) => setError(errText(e, 'The draft could not be discarded.')),
  })
  return (
    <section style={card} aria-label={`Tax year ${y.taxYear}`}>
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'baseline' }}>
        <h3 style={{ margin: 0, fontSize: 15 }}>{y.taxYear} <span style={{ color: '#A0AEC0', fontWeight: 400 }}>({y.label})</span></h3>
        <span style={{ fontSize: 12, fontWeight: 700, color: y.status === 'APPROVED' ? '#68D391' : '#F6AD55' }}>{y.status === 'APPROVED' ? 'Approved' : 'Draft: not used by payroll'}</span>
      </div>
      <p style={{ margin: '6px 0', fontSize: 12, color: '#A0AEC0' }}>
        {y.brackets.length} brackets · rebates R{y.primaryRebate} / R{y.secondaryRebate} / R{y.tertiaryRebate} · UIF ceiling R{y.uifMonthlyCeiling} · SDL {y.sdlRate}
        {y.status === 'DRAFT' ? ` · entered ${fmtDate(y.preparedAt)}` : ` · approved ${fmtDate(y.approvedAt)}`}
      </p>
      <p style={{ margin: '0 0 8px', fontSize: 12, color: '#718096' }}>Source: {y.sourceNote}</p>
      {y.status === 'DRAFT' && y.problems.length > 0 && (
        <ul role="alert" style={{ color: '#FC8181', fontSize: 13, margin: '0 0 8px 18px', padding: 0 }}>{y.problems.map((m, i) => <li key={i}>{m}</li>)}</ul>
      )}
      {y.status === 'DRAFT' && (
        <>
          <details style={{ marginBottom: 10 }}>
            <summary style={{ cursor: 'pointer', fontSize: 13 }}>Review every bracket</summary>
            <table style={{ fontSize: 12, marginTop: 6, borderCollapse: 'collapse' }}>
              <thead><tr><th style={{ textAlign: 'right', padding: '2px 10px' }}>From</th><th style={{ textAlign: 'right', padding: '2px 10px' }}>To</th><th style={{ textAlign: 'right', padding: '2px 10px' }}>Base tax</th><th style={{ textAlign: 'right', padding: '2px 10px' }}>Rate %</th></tr></thead>
              <tbody>{y.brackets.map((b, i) => (
                <tr key={i}><td style={{ textAlign: 'right', padding: '2px 10px' }}>{b.from}</td><td style={{ textAlign: 'right', padding: '2px 10px' }}>{b.to ?? 'and above'}</td>
                  <td style={{ textAlign: 'right', padding: '2px 10px' }}>{b.baseTax}</td><td style={{ textAlign: 'right', padding: '2px 10px' }}>{b.ratePercent}</td></tr>
              ))}</tbody>
            </table>
          </details>
          <label style={lbl} htmlFor={`ty-note-${y.taxYear}`}>What did you check against the SARS pages?</label>
          <textarea id={`ty-note-${y.taxYear}`} style={{ ...inp, minHeight: 50 }} value={note} onChange={e => setNote(e.target.value)} />
          {block && <p role="note" style={{ margin: '8px 0 0', fontSize: 12, color: '#F6AD55' }}>{block}</p>}
          {error && <p role="alert" style={{ margin: '8px 0 0', fontSize: 13, color: '#FC8181' }}>{error}</p>}
          <div style={{ display: 'flex', gap: 8, marginTop: 10 }}>
            <button type="button" style={btn} disabled={!!block || note.trim() === '' || approve.isPending} onClick={() => approve.mutate()}>Approve this year</button>
            <button type="button" style={btnQuiet} onClick={() => onEdit(y)}>Edit</button>
            <button type="button" style={btnQuiet} disabled={discard.isPending} onClick={() => discard.mutate()}>Discard draft</button>
          </div>
        </>
      )}
      {y.status === 'APPROVED' && y.approvalNote && <p style={{ margin: 0, fontSize: 12, color: '#718096' }}>Approval note: {y.approvalNote}</p>}
    </section>
  )
}

export function AdminTaxYearsPage() {
  const qc = useQueryClient()
  const me = authStore.get()?.adminId
  const [form, setForm] = useState<{ value: TaxYearForm; prefilled: boolean } | null>(null)
  const years = useQuery<TaxYear[]>({ queryKey: ['admin-hr-tax-years'], queryFn: async () => unwrap(await adminApi.get('/hr/tax-years')) ?? [] })
  const list = years.data ?? []
  const changed = () => { setForm(null); qc.invalidateQueries({ queryKey: ['admin-hr-tax-years'] }) }
  const startNew = () => {
    const y = yearToEnter(list, new Date()), prev = latestApproved(list)
    setForm(prev ? { value: startingPoint(prev, y), prefilled: true } : { value: blankForm(y), prefilled: false })
  }
  return (
    <div style={{ padding: 24, maxWidth: 1000 }}>
      <h2 style={{ margin: '0 0 4px', color: '#F7FAFC' }}>Payroll tax years</h2>
      <p style={{ margin: '0 0 16px', fontSize: 13, color: '#A0AEC0' }}>
        The statutory figures every company's payroll uses, entered once per tax year. A year is entered as a draft and approved by a second administrator.
        Payroll refuses a period with no approved year. An approved year cannot be changed.
      </p>
      {!form && <button type="button" style={{ ...btn, marginBottom: 14 }} onClick={startNew}>Enter next tax year</button>}
      {form && <YearForm key={form.value.taxYear} initial={form.value} prefilled={form.prefilled} onSaved={changed} onCancel={() => setForm(null)} />}
      {years.isError && <p role="alert" style={{ color: '#FC8181' }}>The tax years could not be loaded.</p>}
      {list.map(y => <YearCard key={y.taxYear} y={y} me={me} onChanged={changed} onEdit={d => setForm({ value: fromDraft(d), prefilled: false })} />)}
    </div>
  )
}
