import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { apiClient } from '../../api/client'
import { useUsers } from '../contracting/useContractUsers'
import { CreativeFreelancerPanel } from './CreativeFreelancerPanel'

interface TimeView { id: string; taskId: string | null; userId: string | null; workDate: string; hours: number; hourlyRate: number | null; cost: number | null; description: string | null; billable: boolean }
interface CostView { id: string; description: string; supplier: string | null; amount: number; costDate: string }
interface Summary {
  revenue: number | null; budget: number | null; loggedHours: number; estimatedHours: number; unratedHours: number
  timeCost: number; otherCost: number; totalCost: number; margin: number | null; marginPercent: number | null
  budgetUsedPercent: number | null; remainingBudget: number | null; overBudget: boolean
  freelancerCost: number | null; billableHours: number; nonBillableHours: number
}
interface Costing { defaultHourlyRate: number | null; editable: boolean; moneyHidden: boolean; summary: Summary; time: TimeView[]; costs: CostView[] }
interface TaskLite { id: string; title: string }
interface PlanLite { milestones: { tasks: TaskLite[] }[]; looseTasks: TaskLite[] }
type ApiError = { response?: { data?: { message?: string } } }

const inp: React.CSSProperties = { padding: '7px 10px', border: '1.5px solid var(--hf-border)', borderRadius: 8, fontSize: 13, boxSizing: 'border-box', background: 'var(--hf-surface)', outline: 'none' }
const btn: React.CSSProperties = { display: 'inline-flex', alignItems: 'center', gap: 6, background: 'var(--hf-primary)', color: 'var(--hf-text-on-solid)', border: 'none', borderRadius: 8, padding: '7px 12px', fontSize: 12, fontWeight: 600, cursor: 'pointer' }
const btn2: React.CSSProperties = { ...btn, background: 'var(--hf-surface)', color: 'var(--hf-text-secondary)', border: '1.5px solid var(--hf-border)', fontWeight: 500 }
const card: React.CSSProperties = { border: '1px solid var(--hf-border)', borderRadius: 10, padding: '10px 12px', background: 'var(--hf-surface)' }
const money = (n: number | null) => n == null ? '—' : `R ${n.toLocaleString('en-ZA', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`
const pct = (n: number | null) => n == null ? '—' : `${n}%`
const today = () => new Date().toISOString().slice(0, 10)
const fmtDate = (d: string) => new Date(d).toLocaleDateString('en-ZA', { day: 'numeric', month: 'short' })

function Stat({ label, value, sub, warn }: { label: string; value: string; sub?: string; warn?: boolean }) {
  return (
    <div style={card}>
      <div style={{ fontSize: 11, color: 'var(--hf-text-muted)' }}>{label}</div>
      <div style={{ fontSize: 16, fontWeight: 700, color: warn ? 'var(--hf-danger, #b42318)' : 'var(--hf-text)' }}>{value}</div>
      {sub && <div style={{ fontSize: 11, color: warn ? 'var(--hf-danger, #b42318)' : 'var(--hf-text-muted)' }}>{sub}</div>}
    </div>
  )
}

/** A job's time, other costs, and what they add up to against the budget and the quote. Money excludes VAT. */
export function CreativeCostingPanel({ jobId }: { jobId: string }) {
  const qc = useQueryClient()
  const { users, nameOf } = useUsers()
  const [error, setError] = useState('')
  const [t, setT] = useState({ workDate: today(), hours: '', taskId: '', userId: '', rate: '', description: '', billable: true })
  const [c, setC] = useState({ description: '', supplier: '', amount: '', costDate: today() })
  const [rate, setRate] = useState<string | null>(null)
  const base = `/api/v1/creative/jobs/${jobId}/costing`
  const key = ['creative-costing', jobId]

  const { data } = useQuery<Costing>({ queryKey: key, queryFn: async () => (await apiClient.get(base)).data?.data })
  const { data: plan } = useQuery<PlanLite>({ queryKey: ['creative-plan', jobId], queryFn: async () => (await apiClient.get(`/api/v1/creative/jobs/${jobId}/plan`)).data?.data })
  const tasks: TaskLite[] = plan ? [...plan.milestones.flatMap(m => m.tasks), ...plan.looseTasks] : []
  const taskName = (id: string | null) => tasks.find(x => x.id === id)?.title

  const done = (res: { data?: { data?: Costing } }) => { setError(''); qc.setQueryData(key, res.data?.data) }
  const fail = (e: ApiError) => setError(e.response?.data?.message || 'That did not work')

  const addTime = useMutation({
    mutationFn: () => apiClient.post(`${base}/time`, { workDate: t.workDate, hours: Number(t.hours), taskId: t.taskId || null, userId: t.userId || null, hourlyRate: t.rate ? Number(t.rate) : null, description: t.description || null, billable: t.billable }),
    onSuccess: r => { done(r); setT({ ...t, hours: '', description: '' }) }, onError: fail,
  })
  const delTime = useMutation({ mutationFn: (id: string) => apiClient.delete(`${base}/time/${id}`), onSuccess: done, onError: fail })
  const addCost = useMutation({
    mutationFn: () => apiClient.post(`${base}/costs`, { description: c.description, supplier: c.supplier || null, amount: Number(c.amount), costDate: c.costDate }),
    onSuccess: r => { done(r); setC({ ...c, description: '', supplier: '', amount: '' }) }, onError: fail,
  })
  const delCost = useMutation({ mutationFn: (id: string) => apiClient.delete(`${base}/costs/${id}`), onSuccess: done, onError: fail })
  const saveRate = useMutation({
    mutationFn: () => apiClient.put(`${base}/rate`, { rate: rate ? Number(rate) : null }),
    onSuccess: r => { done(r); setRate(null) }, onError: fail,
  })

  if (!data) return <div style={{ color: 'var(--hf-text-faint)' }}>Loading costing…</div>
  const s = data.summary
  const editable = data.editable
  const money_ = !data.moneyHidden
  const hoursOk = Number(t.hours) > 0 && Number(t.hours) <= 24
  const amountOk = c.amount !== '' && Number(c.amount) >= 0

  return (
    <div style={{ display: 'grid', gap: 14 }}>
      {error && <div role="alert" style={{ color: 'var(--hf-danger, #b42318)', fontSize: 13 }}>{error}</div>}
      {!editable && <div style={{ fontSize: 12, color: 'var(--hf-text-muted)' }}>This job is closed, so time and costs are read-only.</div>}

      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(150px, 1fr))', gap: 8 }}>
        {money_ && <>
        <Stat label="Quoted (excl. VAT)" value={money(s.revenue)} sub={s.revenue == null ? 'No quote yet' : undefined} />
        <Stat label="Cost so far" value={money(s.totalCost)} sub={`Staff ${money(s.timeCost)} · Freelancers ${money(s.freelancerCost ?? 0)} · Other ${money(s.otherCost)}`} />
        <Stat label="Margin" value={money(s.margin)} sub={s.marginPercent != null ? `${pct(s.marginPercent)} of quote` : undefined} warn={s.margin != null && s.margin < 0} />
        <Stat label="Budget" value={money(s.budget)} sub={s.budget == null ? 'No budget set' : s.overBudget ? `Over by ${money(Math.abs(s.remainingBudget ?? 0))}` : `${pct(s.budgetUsedPercent)} used · ${money(s.remainingBudget)} left`} warn={s.overBudget} />
        </>}
        <Stat label="Hours" value={`${s.loggedHours}h`} sub={s.nonBillableHours > 0 ? `${s.billableHours}h billable · ${s.nonBillableHours}h not` : s.estimatedHours > 0 ? `of ${s.estimatedHours}h estimated` : 'No estimate on tasks'} warn={s.estimatedHours > 0 && s.loggedHours > s.estimatedHours} />
      </div>
      {money_ && s.unratedHours > 0 && (
        <div style={{ fontSize: 12, color: 'var(--hf-danger, #b42318)' }}>
          {s.unratedHours}h have no hourly rate, so their cost is not in the total. Set a default rate below, or edit those entries.
        </div>
      )}

      {editable && money_ && (
        <div style={{ display: 'flex', alignItems: 'center', gap: 8, flexWrap: 'wrap', fontSize: 13 }}>
          <span style={{ color: 'var(--hf-text-secondary)' }}>Default hourly cost rate:</span>
          <input aria-label="Default hourly rate" type="number" min="0" step="1" placeholder="e.g. 350"
            value={rate ?? (data.defaultHourlyRate ?? '')} onChange={e => setRate(e.target.value)} style={{ ...inp, width: 110 }} />
          <button disabled={rate === null || saveRate.isPending} onClick={() => saveRate.mutate()} style={btn2}>Save rate</button>
        </div>
      )}

      <section>
        <h4 style={{ margin: '0 0 6px', fontSize: 13 }}>Time</h4>
        {editable && (
          <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap', marginBottom: 8 }}>
            <input aria-label="Work date" type="date" value={t.workDate} onChange={e => setT({ ...t, workDate: e.target.value })} style={inp} />
            <input aria-label="Hours" type="number" min="0.25" max="24" step="0.25" placeholder="Hours" value={t.hours} onChange={e => setT({ ...t, hours: e.target.value })} style={{ ...inp, width: 80 }} />
            <select aria-label="Person" value={t.userId} onChange={e => setT({ ...t, userId: e.target.value })} style={inp}>
              <option value="">Me</option>
              {users.map(u => <option key={u.id} value={u.id}>{nameOf(u.id)}</option>)}
            </select>
            <select aria-label="Task" value={t.taskId} onChange={e => setT({ ...t, taskId: e.target.value })} style={inp}>
              <option value="">No task</option>
              {tasks.map(x => <option key={x.id} value={x.id}>{x.title}</option>)}
            </select>
            {money_ && <input aria-label="Rate override" type="number" min="0" placeholder="Rate (optional)" value={t.rate} onChange={e => setT({ ...t, rate: e.target.value })} style={{ ...inp, width: 120 }} />}
            <label style={{ display: 'inline-flex', alignItems: 'center', gap: 4, fontSize: 12 }}>
              <input type="checkbox" checked={t.billable} onChange={e => setT({ ...t, billable: e.target.checked })} /> Billable to client
            </label>
            <input aria-label="Note" placeholder="Note" value={t.description} onChange={e => setT({ ...t, description: e.target.value })} style={{ ...inp, flex: 1, minWidth: 120 }} />
            <button disabled={!hoursOk || addTime.isPending} onClick={() => addTime.mutate()} style={btn}>Log time</button>
          </div>
        )}
        {data.time.length === 0 ? <div style={{ fontSize: 12, color: 'var(--hf-text-muted)' }}>No time logged yet.</div> : data.time.map(x => (
          <div key={x.id} style={{ display: 'flex', alignItems: 'center', gap: 10, padding: '6px 0', borderTop: '1px solid var(--hf-border)' }}>
            <div style={{ flex: 1, minWidth: 0 }}>
              <div style={{ fontSize: 13 }}>{x.hours}h{x.billable ? '' : ' (not billable)'} · {x.userId ? nameOf(x.userId) : 'Unknown'}{taskName(x.taskId) ? ` · ${taskName(x.taskId)}` : ''}</div>
              <div style={{ fontSize: 11, color: 'var(--hf-text-muted)' }}>{fmtDate(x.workDate)}{x.description ? ` · ${x.description}` : ''}</div>
            </div>
            {money_ && <div style={{ fontSize: 12, color: x.cost == null ? 'var(--hf-danger, #b42318)' : 'var(--hf-text-secondary)' }}>{x.cost == null ? 'No rate' : money(x.cost)}</div>}
            {editable && <button aria-label="Delete time entry" onClick={() => delTime.mutate(x.id)} style={{ ...btn2, padding: '7px 9px' }}>✕</button>}
          </div>
        ))}
      </section>

      {money_ && <CreativeFreelancerPanel jobId={jobId} onChanged={() => qc.invalidateQueries({ queryKey: key })} />}

      {money_ && <section>
        <h4 style={{ margin: '0 0 6px', fontSize: 13 }}>Other costs (excl. VAT)</h4>
        {editable && (
          <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap', marginBottom: 8 }}>
            <input aria-label="Cost description" placeholder="What" value={c.description} onChange={e => setC({ ...c, description: e.target.value })} style={{ ...inp, flex: 1, minWidth: 140 }} />
            <input aria-label="Supplier" placeholder="Supplier" value={c.supplier} onChange={e => setC({ ...c, supplier: e.target.value })} style={{ ...inp, width: 140 }} />
            <input aria-label="Amount" type="number" min="0" step="0.01" placeholder="Amount" value={c.amount} onChange={e => setC({ ...c, amount: e.target.value })} style={{ ...inp, width: 110 }} />
            <input aria-label="Cost date" type="date" value={c.costDate} onChange={e => setC({ ...c, costDate: e.target.value })} style={inp} />
            <button disabled={!c.description.trim() || !amountOk || addCost.isPending} onClick={() => addCost.mutate()} style={btn}>Add cost</button>
          </div>
        )}
        {data.costs.length === 0 ? <div style={{ fontSize: 12, color: 'var(--hf-text-muted)' }}>No other costs yet.</div> : data.costs.map(x => (
          <div key={x.id} style={{ display: 'flex', alignItems: 'center', gap: 10, padding: '6px 0', borderTop: '1px solid var(--hf-border)' }}>
            <div style={{ flex: 1, minWidth: 0 }}>
              <div style={{ fontSize: 13 }}>{x.description}</div>
              <div style={{ fontSize: 11, color: 'var(--hf-text-muted)' }}>{fmtDate(x.costDate)}{x.supplier ? ` · ${x.supplier}` : ''}</div>
            </div>
            <div style={{ fontSize: 12, color: 'var(--hf-text-secondary)' }}>{money(x.amount)}</div>
            {editable && <button aria-label="Delete cost" onClick={() => delCost.mutate(x.id)} style={{ ...btn2, padding: '7px 9px' }}>✕</button>}
          </div>
        ))}
      </section>}
    </div>
  )
}
