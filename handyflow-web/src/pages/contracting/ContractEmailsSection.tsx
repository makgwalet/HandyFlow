// What was emailed about a contract and whether it arrived. Shows nothing until the first email exists.
import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Mail } from 'lucide-react'
import { apiClient } from '../../api/client'
import { apiError, unwrap } from './contractingApi'
import { canTryAgain, emailProblem, emailStatusLabel, type ContractEmailItem } from './contractEmailRules'

export function ContractEmailsSection({ contractId, canManage }: { contractId: string; canManage: boolean }) {
  const qc = useQueryClient()
  const base = `/api/v1/contracts/${contractId}/emails`
  const [error, setError] = useState('')
  const { data } = useQuery<ContractEmailItem[]>({
    queryKey: ['contract-emails', contractId],
    queryFn: async () => unwrap<ContractEmailItem>(await apiClient.get(base)),
    refetchInterval: 60_000,
  })
  const retry = useMutation({
    mutationFn: async (id: string) => (await apiClient.post(`${base}/${id}/retry`)).data,
    onSuccess: () => { setError(''); qc.invalidateQueries({ queryKey: ['contract-emails', contractId] }) },
    onError: (e) => setError(apiError(e, 'Could not try again')),
  })
  if (!Array.isArray(data) || data.length === 0) return null
  const problem = emailProblem(data)
  return (
    <div style={{ marginBottom: 14, padding: '12px 14px', border: '1px solid var(--hf-border)', borderRadius: 10 }}>
      <div style={{ display: 'flex', alignItems: 'center', gap: 6, fontWeight: 700, fontSize: 13, marginBottom: 6 }}><Mail size={14} /> Emails sent about this contract</div>
      {problem && <div style={{ color: 'var(--hf-danger-text)', fontSize: 12, marginBottom: 6 }}>{problem}</div>}
      {error && <div style={{ color: 'var(--hf-danger-text)', fontSize: 12, marginBottom: 6 }}>{error}</div>}
      {data.slice(0, 8).map(e => (
        <div key={e.id} style={{ display: 'flex', alignItems: 'center', gap: 8, fontSize: 12, padding: '4px 0', borderTop: '1px solid var(--hf-border)' }}>
          <div style={{ flex: 1, minWidth: 0 }}>
            <div style={{ overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>{e.subject}</div>
            <div style={{ color: 'var(--hf-text-muted)' }}>{e.to} · {emailStatusLabel(e)}{e.status === 'FAILED' && e.lastError ? ` · ${e.lastError}` : ''}</div>
          </div>
          {canManage && canTryAgain(e) && (
            <button disabled={retry.isPending} onClick={() => retry.mutate(e.id)}
              style={{ padding: '4px 10px', borderRadius: 8, border: '1px solid var(--hf-border)', background: 'transparent', fontSize: 12, cursor: 'pointer' }}>
              Try again
            </button>
          )}
        </div>
      ))}
    </div>
  )
}
