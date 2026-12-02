import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { apiClient } from '../../api/client'

interface Entry { id: string; workDate: string; units: number; description: string | null; billable: boolean; approved: boolean; cost: number }
interface Doc { id: string; fileName: string; fileSize: number }
interface Freelancer {
  id: string; name: string; skill: string | null; rateType: 'HOURLY' | 'DAILY'; rate: number; currency: string; exchangeRate: number | null; notes: string | null
  approvedUnits: number; pendingUnits: number; billableUnits: number; nonBillableUnits: number; approvedCost: number; pendingCost: number
  entries: Entry[]; documents: Doc[]
}
interface Freelancers { editable: boolean; approvedCost: number; pendingCost: number; freelancers: Freelancer[] }
type ApiError = { response?: { data?: { message?: string } } }

const inp: React.CSSProperties = { padding: '7px 10px', border: '1.5px solid var(--hf-border)', borderRadius: 8, fontSize: 13, boxSizing: 'border-box', background: 'var(--hf-surface)', outline: 'none' }
const btn: React.CSSProperties = { display: 'inline-flex', alignItems: 'center', gap: 6, background: 'var(--hf-primary)', color: 'var(--hf-text-on-solid)', border: 'none', borderRadius: 8, padding: '7px 12px', fontSize: 12, fontWeight: 600, cursor: 'pointer' }
const btn2: React.CSSProperties = { ...btn, background: 'var(--hf-surface)', color: 'var(--hf-text-secondary)', border: '1.5px solid var(--hf-border)', fontWeight: 500 }
const card: React.CSSProperties = { border: '1px solid var(--hf-border)', borderRadius: 10, padding: '10px 12px', background: 'var(--hf-surface)', display: 'grid', gap: 8 }
const money = (n: number) => `R ${n.toLocaleString('en-ZA', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`
const today = () => new Date().toISOString().slice(0, 10)
const fmtDate = (d: string) => new Date(d).toLocaleDateString('en-ZA', { day: 'numeric', month: 'short' })
const fmtSize = (n: number) => n >= 1048576 ? `${(n / 1048576).toFixed(1)} MB` : `${Math.max(1, Math.round(n / 1024))} KB`
const unitName = (t: string) => t === 'DAILY' ? 'day' : 'hour'
const ACCEPT = '.png,.jpg,.jpeg,.gif,.webp,.pdf'

function readBase64(file: File): Promise<string> {
  return new Promise((resolve, reject) => {
    const r = new FileReader()
    r.onload = () => resolve(String(r.result).split(',')[1] ?? '')
    r.onerror = () => reject(new Error('read failed'))
    r.readAsDataURL(file)
  })
}

const emptyForm = { name: '', skill: '', rateType: 'HOURLY', rate: '', currency: 'ZAR', exchangeRate: '', notes: '' }

/**
 * Freelancers on a job. They are cost records only: no login. Entries count towards the job's cost once approved. Finance only.
 * {@code onChanged} lets the costing panel above refresh its totals.
 */
export function CreativeFreelancerPanel({ jobId, onChanged }: { jobId: string; onChanged: () => void }) {
  const qc = useQueryClient()
  const [error, setError] = useState('')
  const [form, setForm] = useState(emptyForm)
  const [editing, setEditing] = useState<string | null>(null)
  const [adding, setAdding] = useState(false)
  const [entry, setEntry] = useState<Record<string, { workDate: string; units: string; description: string; billable: boolean }>>({})
  const base = `/api/v1/creative/jobs/${jobId}/freelancers`
  const key = ['creative-freelancers', jobId]

  const { data } = useQuery<Freelancers>({ queryKey: key, queryFn: async () => (await apiClient.get(base)).data?.data })
  const done = (res: { data?: { data?: Freelancers } }) => { setError(''); qc.setQueryData(key, res.data?.data); onChanged() }
  const fail = (e: ApiError) => setError(e.response?.data?.message || 'That did not work')

  const body = () => ({
    name: form.name, skill: form.skill || null, rateType: form.rateType, rate: Number(form.rate),
    currency: form.currency.toUpperCase() || 'ZAR', exchangeRate: form.currency.toUpperCase() !== 'ZAR' && form.exchangeRate ? Number(form.exchangeRate) : null, notes: form.notes || null,
  })
  const save = useMutation({
    mutationFn: () => editing ? apiClient.put(`${base}/${editing}`, body()) : apiClient.post(base, body()),
    onSuccess: r => { done(r); setForm(emptyForm); setEditing(null); setAdding(false) }, onError: fail,
  })
  const remove = useMutation({ mutationFn: (id: string) => apiClient.delete(`${base}/${id}`), onSuccess: done, onError: fail })
  const addEntry = useMutation({
    mutationFn: ({ id, e }: { id: string; e: { workDate: string; units: string; description: string; billable: boolean } }) =>
      apiClient.post(`${base}/${id}/entries`, { workDate: e.workDate, units: Number(e.units), description: e.description || null, billable: e.billable }),
    onSuccess: (r, v) => { done(r); setEntry({ ...entry, [v.id]: { workDate: today(), units: '', description: '', billable: true } }) }, onError: fail,
  })
  const act = useMutation({
    mutationFn: ({ id, entryId, what }: { id: string; entryId: string; what: 'approve' | 'reopen' | 'delete' }) =>
      what === 'delete' ? apiClient.delete(`${base}/${id}/entries/${entryId}`) : apiClient.post(`${base}/${id}/entries/${entryId}/${what}`),
    onSuccess: done, onError: fail,
  })
  const upload = useMutation({
    mutationFn: async ({ id, file }: { id: string; file: File }) => apiClient.post(`${base}/${id}/documents`, { fileName: file.name, fileBase64: await readBase64(file) }),
    onSuccess: done, onError: fail,
  })
  const removeDoc = useMutation({ mutationFn: ({ id, docId }: { id: string; docId: string }) => apiClient.delete(`${base}/${id}/documents/${docId}`), onSuccess: done, onError: fail })

  const download = async (id: string, d: Doc) => {
    try {
      const res = await apiClient.get(`${base}/${id}/documents/${d.id}/file`, { responseType: 'blob' })
      const url = URL.createObjectURL(res.data)
      const el = document.createElement('a')
      el.href = url; el.download = d.fileName
      document.body.appendChild(el); el.click(); el.remove()
      URL.revokeObjectURL(url)
    } catch { setError('The file could not be downloaded') }
  }

  const startEdit = (f: Freelancer) => {
    setEditing(f.id); setAdding(true)
    setForm({ name: f.name, skill: f.skill ?? '', rateType: f.rateType, rate: String(f.rate), currency: f.currency, exchangeRate: f.exchangeRate == null ? '' : String(f.exchangeRate), notes: f.notes ?? '' })
  }

  if (!data) return <div style={{ color: 'var(--hf-text-faint)' }}>Loading freelancers…</div>
  const editable = data.editable
  const foreign = form.currency.toUpperCase() !== 'ZAR' && form.currency !== ''
  const formOk = form.name.trim() !== '' && form.rate !== '' && Number(form.rate) >= 0 && form.currency.length === 3 && (!foreign || Number(form.exchangeRate) > 0)
  const entryOf = (id: string) => entry[id] ?? { workDate: today(), units: '', description: '', billable: true }
  const locked = (f: Freelancer) => f.entries.length > 0

  return (
    <section style={{ display: 'grid', gap: 8 }}>
      <div style={{ display: 'flex', alignItems: 'center', gap: 10, flexWrap: 'wrap' }}>
        <h4 style={{ margin: 0, fontSize: 13 }}>Freelancers (excl. VAT)</h4>
        <span style={{ fontSize: 12, color: 'var(--hf-text-muted)' }}>
          Counts towards cost: {money(data.approvedCost)}{data.pendingCost > 0 ? ` · Waiting for approval: ${money(data.pendingCost)}` : ''}
        </span>
        {editable && !adding && <button style={{ ...btn2, marginLeft: 'auto' }} onClick={() => { setAdding(true); setEditing(null); setForm(emptyForm) }}>Add freelancer</button>}
      </div>
      <div style={{ fontSize: 11, color: 'var(--hf-text-muted)' }}>Freelancers are not HandyFlow users and cannot sign in. Only approved entries count as cost.</div>
      {error && <div role="alert" style={{ color: 'var(--hf-danger, #b42318)', fontSize: 13 }}>{error}</div>}

      {adding && editable && (
        <div style={card}>
          <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap' }}>
            <input aria-label="Freelancer name" placeholder="Name" value={form.name} onChange={e => setForm({ ...form, name: e.target.value })} style={{ ...inp, flex: 1, minWidth: 140 }} />
            <input aria-label="Skill" placeholder="Skill, e.g. illustration" value={form.skill} onChange={e => setForm({ ...form, skill: e.target.value })} style={{ ...inp, width: 170 }} />
            <select aria-label="Rate type" value={form.rateType} disabled={editing != null && !!data.freelancers.find(x => x.id === editing && locked(x))}
              onChange={e => setForm({ ...form, rateType: e.target.value })} style={inp}>
              <option value="HOURLY">Per hour</option>
              <option value="DAILY">Per day</option>
            </select>
            <input aria-label="Agreed rate" type="number" min="0" step="0.01" placeholder="Rate" value={form.rate} onChange={e => setForm({ ...form, rate: e.target.value })} style={{ ...inp, width: 100 }} />
            <input aria-label="Currency" maxLength={3} placeholder="ZAR" value={form.currency} onChange={e => setForm({ ...form, currency: e.target.value.toUpperCase() })} style={{ ...inp, width: 70 }} />
            {foreign && <input aria-label="Exchange rate to rand" type="number" min="0" step="0.0001" placeholder="Rand per 1" value={form.exchangeRate} onChange={e => setForm({ ...form, exchangeRate: e.target.value })} style={{ ...inp, width: 110 }} />}
          </div>
          <input aria-label="Notes" placeholder="Notes (optional)" value={form.notes} onChange={e => setForm({ ...form, notes: e.target.value })} style={inp} />
          <div style={{ display: 'flex', gap: 6 }}>
            <button disabled={!formOk || save.isPending} onClick={() => save.mutate()} style={btn}>{editing ? 'Save changes' : 'Add freelancer'}</button>
            <button onClick={() => { setAdding(false); setEditing(null); setForm(emptyForm) }} style={btn2}>Cancel</button>
          </div>
          {editing && <div style={{ fontSize: 11, color: 'var(--hf-text-muted)' }}>A new rate applies to entries not yet approved. Approved entries keep the rate they were approved at.</div>}
        </div>
      )}

      {data.freelancers.length === 0 && !adding && <div style={{ fontSize: 12, color: 'var(--hf-text-muted)' }}>No freelancers on this job.</div>}

      {data.freelancers.map(f => {
        const e = entryOf(f.id)
        const unitsOk = Number(e.units) > 0 && Number(e.units) <= (f.rateType === 'DAILY' ? 1 : 24)
        return (
          <div key={f.id} style={card}>
            <div style={{ display: 'flex', alignItems: 'center', gap: 10, flexWrap: 'wrap' }}>
              <div style={{ flex: 1, minWidth: 0 }}>
                <div style={{ fontSize: 13, fontWeight: 600 }}>{f.name}{f.skill ? ` · ${f.skill}` : ''}</div>
                <div style={{ fontSize: 11, color: 'var(--hf-text-muted)' }}>
                  {f.currency} {f.rate.toLocaleString('en-ZA')} per {unitName(f.rateType)}{f.currency !== 'ZAR' && f.exchangeRate ? ` · R${f.exchangeRate} per ${f.currency}` : ''}
                </div>
              </div>
              <div style={{ fontSize: 12, textAlign: 'right' }}>
                <div>{money(f.approvedCost)} approved ({f.approvedUnits} {unitName(f.rateType)}{f.approvedUnits === 1 ? '' : 's'})</div>
                {f.pendingUnits > 0 && <div style={{ color: 'var(--hf-text-muted)' }}>{money(f.pendingCost)} waiting ({f.pendingUnits})</div>}
                {f.nonBillableUnits > 0 && <div style={{ color: 'var(--hf-text-muted)' }}>{f.nonBillableUnits} not billable to the client</div>}
              </div>
              {editable && <button style={btn2} onClick={() => startEdit(f)}>Edit</button>}
              {editable && !locked(f) && <button aria-label={`Remove ${f.name}`} style={{ ...btn2, padding: '7px 9px' }} onClick={() => remove.mutate(f.id)}>✕</button>}
            </div>

            {editable && (
              <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap' }}>
                <input aria-label={`Date for ${f.name}`} type="date" value={e.workDate} onChange={ev => setEntry({ ...entry, [f.id]: { ...e, workDate: ev.target.value } })} style={inp} />
                <input aria-label={`${f.rateType === 'DAILY' ? 'Days' : 'Hours'} for ${f.name}`} type="number" min="0.25" max={f.rateType === 'DAILY' ? 1 : 24} step="0.25"
                  placeholder={f.rateType === 'DAILY' ? 'Days' : 'Hours'} value={e.units} onChange={ev => setEntry({ ...entry, [f.id]: { ...e, units: ev.target.value } })} style={{ ...inp, width: 80 }} />
                <input aria-label={`Work done by ${f.name}`} placeholder="Work done" value={e.description} onChange={ev => setEntry({ ...entry, [f.id]: { ...e, description: ev.target.value } })} style={{ ...inp, flex: 1, minWidth: 140 }} />
                <label style={{ display: 'inline-flex', alignItems: 'center', gap: 4, fontSize: 12 }}>
                  <input type="checkbox" checked={e.billable} onChange={ev => setEntry({ ...entry, [f.id]: { ...e, billable: ev.target.checked } })} /> Billable to client
                </label>
                <button disabled={!unitsOk || addEntry.isPending} onClick={() => addEntry.mutate({ id: f.id, e })} style={btn}>Log work</button>
              </div>
            )}

            {f.entries.map(x => (
              <div key={x.id} style={{ display: 'flex', alignItems: 'center', gap: 10, padding: '6px 0', borderTop: '1px solid var(--hf-border)' }}>
                <div style={{ flex: 1, minWidth: 0 }}>
                  <div style={{ fontSize: 13 }}>{x.units} {unitName(f.rateType)}{x.units === 1 ? '' : 's'}{x.billable ? '' : ' · not billable'}</div>
                  <div style={{ fontSize: 11, color: 'var(--hf-text-muted)' }}>{fmtDate(x.workDate)}{x.description ? ` · ${x.description}` : ''}</div>
                </div>
                <div style={{ fontSize: 12, color: 'var(--hf-text-secondary)' }}>{money(x.cost)}</div>
                <span style={{ fontSize: 11, color: x.approved ? 'var(--hf-success, #067647)' : 'var(--hf-text-muted)' }}>{x.approved ? 'Approved' : 'Waiting'}</span>
                {editable && (x.approved
                  ? <button style={btn2} onClick={() => act.mutate({ id: f.id, entryId: x.id, what: 'reopen' })}>Reopen</button>
                  : <>
                      <button style={btn} onClick={() => act.mutate({ id: f.id, entryId: x.id, what: 'approve' })}>Approve</button>
                      <button aria-label="Delete entry" style={{ ...btn2, padding: '7px 9px' }} onClick={() => act.mutate({ id: f.id, entryId: x.id, what: 'delete' })}>✕</button>
                    </>)}
              </div>
            ))}

            <div style={{ display: 'flex', alignItems: 'center', gap: 8, flexWrap: 'wrap', borderTop: '1px solid var(--hf-border)', paddingTop: 6 }}>
              <span style={{ fontSize: 12, color: 'var(--hf-text-secondary)' }}>Documents:</span>
              {f.documents.length === 0 && <span style={{ fontSize: 12, color: 'var(--hf-text-muted)' }}>none</span>}
              {f.documents.map(d => (
                <span key={d.id} style={{ display: 'inline-flex', alignItems: 'center', gap: 4, fontSize: 12 }}>
                  <button style={{ ...btn2, padding: '4px 8px' }} onClick={() => download(f.id, d)}>{d.fileName} ({fmtSize(d.fileSize)})</button>
                  {editable && <button aria-label={`Remove ${d.fileName}`} style={{ ...btn2, padding: '4px 7px' }} onClick={() => removeDoc.mutate({ id: f.id, docId: d.id })}>✕</button>}
                </span>
              ))}
              {editable && (
                <label style={{ ...btn2, cursor: 'pointer' }}>
                  Attach invoice or timesheet
                  <input aria-label={`Attach document for ${f.name}`} type="file" accept={ACCEPT} style={{ display: 'none' }}
                    onChange={ev => { const file = ev.target.files?.[0]; if (file) upload.mutate({ id: f.id, file }); ev.target.value = '' }} />
                </label>
              )}
              <span style={{ fontSize: 11, color: 'var(--hf-text-muted)' }}>PDF or image</span>
            </div>
          </div>
        )
      })}
    </section>
  )
}
