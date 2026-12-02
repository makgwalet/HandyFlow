// Desk > Approvals: requests waiting for my decision (a Desk administrator sees everyone's).
import { useQuery } from '@tanstack/react-query'
import { apiClient } from '../../api/client'
import { ApprovalDecision } from './ApprovalDecision'

interface QueueItem { ticketId: string; ticketNumber: string; subject: string; requesterName: string; itemName: string | null; createdAt: string }

export function DeskApprovalsPanel() {
  const { data, isLoading } = useQuery<QueueItem[]>({
    queryKey: ['desk-approvals'],
    queryFn: async () => { const r = await apiClient.get('/api/v1/desk/approvals'); return r.data?.data ?? r.data },
  })
  if (isLoading) return <p style={{ fontSize: 13, color: 'var(--hf-text-muted)' }}>Loading...</p>
  if (!data || data.length === 0) {
    return <div style={{ padding: 32, textAlign: 'center', color: 'var(--hf-text-muted)', fontSize: 14 }}>Nothing is waiting for your approval.</div>
  }
  return (
    <div style={{ maxWidth: 760 }}>
      {data.map(q => (
        <div key={q.ticketId} style={{ background: 'var(--hf-surface)', border: '1px solid var(--hf-border)', borderRadius: 12, padding: '16px 20px', marginBottom: 14 }}>
          <div style={{ display: 'flex', justifyContent: 'space-between', gap: 12, marginBottom: 10 }}>
            <div>
              <div style={{ fontWeight: 700, fontSize: 14 }}>{q.ticketNumber} - {q.subject}</div>
              <div style={{ fontSize: 12, color: 'var(--hf-text-muted)', marginTop: 3 }}>
                {q.requesterName}{q.itemName ? ` · ${q.itemName}` : ''} · {new Date(q.createdAt).toLocaleDateString('en-ZA', { day: 'numeric', month: 'short' })}
              </div>
            </div>
          </div>
          <ApprovalDecision ticketId={q.ticketId} />
        </div>
      ))}
    </div>
  )
}
