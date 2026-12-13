// What this organisation used each month. Administrators only.
import { useQuery } from '@tanstack/react-query'
import { apiClient } from '../../api/client'
import { unwrapOne } from './contractingApi'
import { USAGE_COLUMNS, usageRows } from './contractFeatures'

export function UsageTab() {
  const { data, isLoading } = useQuery<Record<string, Record<string, number>>>({
    queryKey: ['contract-usage'],
    queryFn: async () => unwrapOne<Record<string, Record<string, number>>>(await apiClient.get('/api/v1/contracts/usage?months=12')),
  })
  const rows = usageRows(data)
  if (isLoading) return <div style={{ fontSize: 13, color: 'var(--hf-text-muted)' }}>Loading…</div>
  if (rows.length === 0) return <div style={{ fontSize: 13, color: 'var(--hf-text-muted)' }}>Nothing counted yet. Figures appear once contracts are made and signed.</div>
  const cell = { padding: '8px 10px', textAlign: 'right' as const, fontSize: 13 }
  return (
    <div style={{ overflowX: 'auto' }}>
      <div style={{ fontSize: 12, color: 'var(--hf-text-muted)', marginBottom: 8 }}>Counted by calendar month (South African time), for the last 12 months.</div>
      <table style={{ borderCollapse: 'collapse', width: '100%' }}>
        <thead>
          <tr>
            <th style={{ ...cell, textAlign: 'left' }}>Month</th>
            {USAGE_COLUMNS.map(c => <th key={c.key} style={cell}>{c.label}</th>)}
          </tr>
        </thead>
        <tbody>
          {rows.map(r => (
            <tr key={r.month} style={{ borderTop: '1px solid var(--hf-border)' }}>
              <td style={{ ...cell, textAlign: 'left', fontWeight: 600 }}>{r.label}</td>
              {r.values.map((v, i) => <td key={USAGE_COLUMNS[i].key} style={cell}>{v}</td>)}
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}
