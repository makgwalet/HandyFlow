// Approve / decline box for a request that is waiting for approval. Used in the queue and on the ticket.
import { useState } from 'react'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { apiClient } from '../../api/client'
import { decisionError } from './desk.logic'

export function ApprovalDecision({ ticketId, onDone }: { ticketId: string; onDone?: () => void }) {
  const qc = useQueryClient()
  const [comment, setComment] = useState('')
  const [error, setError] = useState('')
  const decide = useMutation({
    mutationFn: async (approve: boolean) => {
      const r = await apiClient.post(`/api/v1/desk/tickets/${ticketId}/approval`, { approve, comment: comment.trim() || null })
      return r.data?.data ?? r.data
    },
    onSuccess: () => {
      setError('')
      qc.invalidateQueries({ queryKey: ['desk-approvals'] })
      qc.invalidateQueries({ queryKey: ['desk-tickets'] })
      qc.invalidateQueries({ queryKey: ['desk-ticket', ticketId] })
      onDone?.()
    },
    onError: (e: any) => setError(e?.response?.data?.message ?? 'Could not save the decision.'),
  })
  const go = (approve: boolean) => {
    const problem = decisionError(approve, comment)
    if (problem) { setError(problem); return }
    setError('')
    decide.mutate(approve)
  }
  return (
    <div>
      <textarea aria-label="Comment" placeholder="Comment (required when declining)" value={comment} maxLength={500}
        onChange={e => setComment(e.target.value)}
        style={{ width: '100%', minHeight: 60, padding: '8px 10px', border: '1.5px solid var(--hf-border)', borderRadius: 8, fontSize: 13, boxSizing: 'border-box', fontFamily: 'inherit', background: 'var(--hf-surface)' }} />
      {error && <div role="alert" style={{ marginTop: 8, fontSize: 12, color: 'var(--hf-danger-text)' }}>{error}</div>}
      <div style={{ display: 'flex', gap: 8, marginTop: 10 }}>
        <button disabled={decide.isPending} onClick={() => go(true)}
          style={{ padding: '8px 16px', borderRadius: 8, border: 'none', background: 'var(--hf-primary)', color: 'var(--hf-text-on-solid)', fontWeight: 600, fontSize: 13, cursor: 'pointer' }}>Approve</button>
        <button disabled={decide.isPending} onClick={() => go(false)}
          style={{ padding: '8px 16px', borderRadius: 8, border: '1.5px solid var(--hf-danger-text)', background: 'var(--hf-surface)', color: 'var(--hf-danger-text)', fontWeight: 600, fontSize: 13, cursor: 'pointer' }}>Decline</button>
      </div>
    </div>
  )
}
