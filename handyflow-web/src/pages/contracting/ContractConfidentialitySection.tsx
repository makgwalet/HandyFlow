// Marks a contract confidential and says who may open it. Hidden from everyone else (they get "not found", not "forbidden").
import { useEffect, useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Lock } from 'lucide-react'
import { apiClient } from '../../api/client'
import { apiError, unwrapOne } from './contractingApi'
import { useUsers, userName } from './useContractUsers'
import { accessSummary, toggleNamed, type ConfidentialityView } from './confidentialityRules'

export function ContractConfidentialitySection({ contractId }: { contractId: string }) {
  const qc = useQueryClient()
  const base = `/api/v1/contracts/${contractId}/confidentiality`
  const { users, nameOf } = useUsers()
  const { data } = useQuery<ConfidentialityView>({ queryKey: ['contract-confidentiality', contractId], queryFn: async () => unwrapOne<ConfidentialityView>(await apiClient.get(base)) })
  const [confidential, setConfidential] = useState(false)
  const [named, setNamed] = useState<string[]>([])
  const [error, setError] = useState('')
  useEffect(() => { if (data) { setConfidential(data.confidential); setNamed(data.named) } }, [data])
  const save = useMutation({
    mutationFn: async () => (await apiClient.put(base, { confidential, named })).data,
    onSuccess: () => { setError(''); qc.invalidateQueries({ queryKey: ['contract-confidentiality', contractId] }); qc.invalidateQueries({ queryKey: ['contracts'] }) },
    onError: (e) => setError(apiError(e, 'Could not save')),
  })
  if (!data) return null
  const dirty = confidential !== data.confidential || [...named].sort().join() !== [...data.named].sort().join()
  return (
    <div style={{ marginBottom: 14, padding: '12px 14px', border: '1px solid var(--hf-border)', borderRadius: 10 }}>
      <div style={{ display: 'flex', alignItems: 'center', gap: 6, fontWeight: 700, fontSize: 13, marginBottom: 6 }}><Lock size={14} /> Confidentiality</div>
      <div style={{ fontSize: 12, color: 'var(--hf-text-muted)', marginBottom: 8 }}>{accessSummary({ ...data, confidential, named }, nameOf)}</div>
      {data.canChange && (
        <>
          <label style={{ display: 'flex', alignItems: 'center', gap: 6, fontSize: 13, marginBottom: 8 }}>
            <input type="checkbox" checked={confidential} onChange={e => setConfidential(e.target.checked)} /> Confidential: only the people named below can open it
          </label>
          {confidential && (
            <div style={{ display: 'flex', flexWrap: 'wrap', gap: 6, marginBottom: 8 }}>
              {users.filter(u => u.id !== data.creator).map(u => (
                <label key={u.id} style={{ fontSize: 12, display: 'flex', alignItems: 'center', gap: 4, padding: '3px 8px', border: '1px solid var(--hf-border)', borderRadius: 999 }}>
                  <input type="checkbox" checked={named.includes(u.id)} onChange={() => setNamed(toggleNamed(named, u.id, data.creator))} /> {userName(u)}
                </label>
              ))}
            </div>
          )}
          {error && <div style={{ color: 'var(--hf-danger-text)', fontSize: 12, marginBottom: 6 }}>{error}</div>}
          <button disabled={!dirty || save.isPending} onClick={() => save.mutate()}
            style={{ padding: '6px 14px', borderRadius: 8, border: 'none', background: 'var(--hf-primary)', color: '#fff', fontSize: 12, fontWeight: 600, cursor: dirty ? 'pointer' : 'default', opacity: dirty ? 1 : 0.5 }}>
            Save
          </button>
        </>
      )}
    </div>
  )
}
