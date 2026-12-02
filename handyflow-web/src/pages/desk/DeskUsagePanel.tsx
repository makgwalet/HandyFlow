// Plan and usage (DESK_MANAGE): what the company has used against its tier, and which tier features it has.
import { useQuery } from '@tanstack/react-query'
import { apiClient } from '../../api/client'
import { meterText, usageBanner, type UsageMeter } from './desk.logic'

export interface DeskUsageData {
  period: string; tier: string | null; limitsProvisional: boolean; enforced: boolean
  meters: UsageMeter[]; features: { key: string; label: string; enabled: boolean }[]
}

export function useDeskUsage() {
  return useQuery<DeskUsageData>({
    queryKey: ['desk-usage'],
    queryFn: async () => { const r = await apiClient.get('/api/v1/desk/usage'); return r.data?.data ?? r.data },
    staleTime: 60_000,
  })
}

const box: React.CSSProperties = { background: 'var(--hf-surface)', border: '1px solid var(--hf-border)', borderRadius: 12, padding: '18px 20px', marginBottom: 18 }

/** A thin strip shown above the ticket list when a meter is at 80% or more. */
export function UsageBanner() {
  const { data } = useDeskUsage()
  const text = data ? usageBanner(data.meters) : null
  if (!text) return null
  return <div role="status" style={{ ...box, padding: '10px 16px', marginBottom: 14, background: 'var(--hf-warning-soft)', color: 'var(--hf-warning-text)', fontSize: 13 }}>{text}</div>
}

export function DeskUsagePanel() {
  const { data } = useDeskUsage()
  if (!data) return null
  const barColor = (level: string) => level === 'AT_LIMIT' ? 'var(--hf-danger-text)' : level === 'CLOSE_TO_LIMIT' || level === 'NEAR_LIMIT' ? 'var(--hf-warning-text)' : 'var(--hf-primary)'
  return (
    <div style={box}>
      <h3 style={{ margin: '0 0 6px', fontSize: 15, fontWeight: 800 }}>Plan and usage</h3>
      <p style={{ margin: '0 0 14px', fontSize: 13, color: 'var(--hf-text-muted)' }}>
        {data.tier ? <>Your plan: <strong>{data.tier.charAt(0) + data.tier.slice(1).toLowerCase()}</strong>.{data.limitsProvisional ? ' These limits are provisional.' : ''} </> : 'No plan tier has been assigned yet, so there are no limits. '}
        Counts are for {data.period}. Status changes, messages and internal notes never use up your allowance; a ticket counts once, when it is created.
        {data.enforced ? ' Limits are enforced for new tickets and new files only; everything you already have stays available.' : ' Limits are shown for information; nothing is blocked.'}
      </p>
      {data.meters.map(m => (
        <div key={m.key} style={{ marginBottom: 12 }}>
          <div style={{ display: 'flex', justifyContent: 'space-between', fontSize: 13 }}>
            <span>{m.label}</span><span style={{ color: 'var(--hf-text-muted)' }}>{meterText(m)}</span>
          </div>
          {m.metered && m.limit != null && (
            <div style={{ height: 6, borderRadius: 3, background: 'var(--hf-surface-muted)', marginTop: 4 }}>
              <div style={{ height: 6, borderRadius: 3, width: `${Math.min(100, m.percent ?? 0)}%`, background: barColor(m.level) }} />
            </div>
          )}
        </div>
      ))}
      <div style={{ fontSize: 12, fontWeight: 700, margin: '16px 0 6px' }}>Included with your plan</div>
      {data.features.map(f => (
        <div key={f.key} style={{ fontSize: 13, padding: '2px 0', color: f.enabled ? 'inherit' : 'var(--hf-text-faint)' }}>
          {f.enabled ? 'Included' : 'Not in your plan'}: {f.label}
        </div>
      ))}
    </div>
  )
}
