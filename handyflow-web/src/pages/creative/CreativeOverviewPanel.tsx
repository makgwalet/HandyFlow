import { useQuery } from '@tanstack/react-query'
import { apiClient } from '../../api/client'

interface LossJob { id: string; title: string; revenue: number; cost: number; margin: number }
interface Overview {
  inProgress: number; awaitingApproval: number; awaitingApprovalOver7Days: number; overdue: number; dueNext7Days: number; openScopeChanges: number
  activeRetainers: number; retainerMonthlyFees: number; retainerMonthsToInvoice: number
  last90Days: { revenue: number; cost: number; margin: number; marginPercent: number | null; unratedHours: number; jobsWithoutRevenue: number; truncated: boolean; lossMakingJobs: LossJob[] }
}
type ApiError = { response?: { data?: { message?: string } } }

const card: React.CSSProperties = { border: '1px solid var(--hf-border)', borderRadius: 10, padding: '12px 14px', background: 'var(--hf-surface)' }
const danger = 'var(--hf-danger, #b42318)'
const money = (n: number) => `R ${n.toLocaleString('en-ZA', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`

function Tile({ label, value, note, alert }: { label: string; value: string | number; note?: string; alert?: boolean }) {
  return (
    <div style={card}>
      <div style={{ fontSize: 12, color: 'var(--hf-text-muted)' }}>{label}</div>
      <div style={{ fontSize: 24, fontWeight: 700, color: alert ? danger : undefined }}>{value}</div>
      {note && <div style={{ fontSize: 11, color: 'var(--hf-text-muted)' }}>{note}</div>}
    </div>
  )
}

/** The studio at a glance. Money excludes VAT. */
export function CreativeOverviewPanel() {
  const { data: o, error, isLoading } = useQuery<Overview>({
    queryKey: ['creative-overview'],
    queryFn: async () => (await apiClient.get('/api/v1/creative/reports/overview')).data,
    retry: false,
  })
  const message = (error as ApiError | null)?.response?.data?.message

  if (isLoading) return <div style={{ color: 'var(--hf-text-faint)' }}>Loading…</div>
  if (message) return <div role="alert" style={{ color: danger, fontSize: 13 }}>{message}</div>
  if (!o) return null
  const l = o.last90Days

  return (
    <div style={{ display: 'grid', gap: 16 }}>
      <div>
        <div style={{ fontSize: 13, fontWeight: 700, marginBottom: 8 }}>Needs attention</div>
        <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(170px, 1fr))', gap: 10 }}>
          <Tile label="Overdue jobs" value={o.overdue} alert={o.overdue > 0} />
          <Tile label="Due in the next 7 days" value={o.dueNext7Days} />
          <Tile label="Waiting on the client" value={o.awaitingApproval} note={`${o.awaitingApprovalOver7Days} for more than 7 days`} alert={o.awaitingApprovalOver7Days > 0} />
          <Tile label="Scope changes to decide" value={o.openScopeChanges} alert={o.openScopeChanges > 0} />
          <Tile label="In progress" value={o.inProgress} note="including revisions" />
        </div>
      </div>

      <div>
        <div style={{ fontSize: 13, fontWeight: 700, marginBottom: 8 }}>Retainers</div>
        <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(170px, 1fr))', gap: 10 }}>
          <Tile label="Active retainers" value={o.activeRetainers} />
          <Tile label="Monthly fees" value={money(o.retainerMonthlyFees)} note="excludes VAT" />
          <Tile label="Months ready to invoice" value={o.retainerMonthsToInvoice} alert={o.retainerMonthsToInvoice > 0} />
        </div>
      </div>

      <div>
        <div style={{ fontSize: 13, fontWeight: 700, marginBottom: 8 }}>Last 90 days (jobs created)</div>
        <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(170px, 1fr))', gap: 10 }}>
          <Tile label="Revenue" value={money(l.revenue)} note={l.jobsWithoutRevenue > 0 ? `${l.jobsWithoutRevenue} ${l.jobsWithoutRevenue === 1 ? 'job has' : 'jobs have'} no quote` : undefined} />
          <Tile label="Cost" value={money(l.cost)} note={l.unratedHours > 0 ? `${l.unratedHours} ${l.unratedHours === 1 ? 'hour has' : 'hours have'} no rate` : undefined} />
          <Tile label="Margin" value={money(l.margin)} note={l.marginPercent != null ? `${l.marginPercent}% of revenue` : undefined} alert={l.margin < 0} />
        </div>
        {l.truncated && <div style={{ fontSize: 12, color: 'var(--hf-text-muted)', marginTop: 6 }}>Only the first 2,000 jobs were read.</div>}
        {l.lossMakingJobs.length > 0 && (
          <div style={{ ...card, marginTop: 10 }}>
            <div style={{ fontSize: 12, fontWeight: 600, marginBottom: 6 }}>Jobs losing money</div>
            {l.lossMakingJobs.map(j => (
              <div key={j.id} style={{ display: 'flex', gap: 8, fontSize: 12, padding: '3px 0' }}>
                <span>{j.title}</span>
                <span style={{ marginLeft: 'auto', color: danger }}>{money(j.margin)}</span>
              </div>
            ))}
          </div>
        )}
      </div>
    </div>
  )
}
