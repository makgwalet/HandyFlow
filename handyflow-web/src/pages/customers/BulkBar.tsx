import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { apiClient } from '../../api/client'
import { unwrapList } from './crmApi'
import { usePermission } from '../../hooks/usePermission'
import { chunk, mergeResults, BULK_ACTIONS, deleteConfirmText, deleteMessage, bulkBody, bulkProblem, campaignChoices, campaignLabel, confirmText, needsConfirm, resultMessage, type BulkAction, type BulkResult, type CampaignChoice } from './bulk.logic'
import { addedText } from './campaigns.logic'
import { STATUS_CHOICES } from './filters.logic'
import { LOST_REASONS, STAGES, STAGE_LABEL } from './pipeline.logic'
import type { TagUse } from './tags.logic'

interface UserRow { id: string; firstName?: string; lastName?: string; email?: string }
const userName = (u: UserRow) => [u.firstName, u.lastName].filter(Boolean).join(' ') || u.email || 'User'

/** Appears when customers are picked on the list: one change for all of them. */
/** {@code onResult} hears every outcome (the bar may disappear when everything picked is gone); {@code onKeep} gets the ids still worth keeping picked after a delete. */
export function BulkBar({ selected, tags, onClear, onResult, onKeep }: { selected: Set<string>; tags: TagUse[]; onClear: () => void; onResult?: (text: string) => void; onKeep?: (ids: string[]) => void }) {
  const canDelete = usePermission('CUSTOMER_DELETE')
  const [deleting, setDeleting] = useState(false)
  const qc = useQueryClient()
  const [action, setAction] = useState<BulkAction>('ADD_TAG')
  const [tag, setTag] = useState('')
  const [owner, setOwner] = useState<string | null>(null) // null = not chosen yet, '' = nobody
  const [campaign, setCampaign] = useState('')
  const [status, setStatus] = useState('')
  const [confirming, setConfirming] = useState(false)
  const [stage, setStage] = useState('')
  const [lostReason, setLostReason] = useState('')
  const [lostNote, setLostNote] = useState('')
  const [message, setMessage] = useState('')
  const campaigns = useQuery({
    queryKey: ['crm', 'campaigns'], retry: false, enabled: action === 'ADD_TO_CAMPAIGN',
    queryFn: async () => unwrapList<CampaignChoice>(await apiClient.get('/api/v1/crm/campaigns')),
  })
  const users = useQuery({
    queryKey: ['crm', 'task-users'], retry: false,
    queryFn: async () => unwrapList<UserRow>(await apiClient.get('/api/v1/identity/users', { params: { size: 200 } })),
  })
  const run = useMutation({
    mutationFn: async (): Promise<string> => {
      if (action === 'ADD_TO_CAMPAIGN') {
        const res = await apiClient.post(`/api/v1/crm/campaigns/${campaign}/people`, { customerIds: [...selected] })
        return addedText((res.data?.data ?? res.data) as { added: number; alreadyIn: number; skipped: number })
      }
      const results: BulkResult[] = []
      for (const ids of chunk([...selected])) {
        const res = await apiClient.post('/api/v1/crm/customers/bulk', bulkBody(action, new Set(ids), tag, owner ?? '', status, stage, lostReason, lostNote))
        results.push((res.data?.data ?? res.data) as BulkResult)
      }
      return resultMessage(mergeResults(results))
    },
    onSuccess: text => {
      setMessage(text)
      onResult?.(text)
      qc.invalidateQueries({ queryKey: ['customers'] })
      qc.invalidateQueries({ queryKey: ['crm', 'campaigns'] })
    },
    onError: (e: unknown) => {
      const m = (e as { response?: { data?: { message?: string } } } | null)?.response?.data?.message
      setMessage(m || 'The change could not be made. Try again.')
    },
  })
  const del = useMutation({
    mutationFn: async () => {
      const results: BulkResult[] = []
      for (const ids of chunk([...selected])) {
        const res = await apiClient.post('/api/v1/crm/customers/bulk/delete', { ids })
        results.push((res.data?.data ?? res.data) as BulkResult)
      }
      return mergeResults(results)
    },
    onSuccess: r => {
      const text = deleteMessage(r)
      setMessage(text); setDeleting(false)
      onResult?.(text)
      onKeep?.(r.failures.map(f => f.id))
      qc.invalidateQueries({ queryKey: ['customers'] })
    },
    onError: (e: unknown) => {
      setDeleting(false)
      const m = (e as { response?: { data?: { message?: string } } } | null)?.response?.data?.message
      setMessage(m || 'The customers could not be deleted. Try again.')
    },
  })
  const problem = bulkProblem(action, selected.size, tag, owner !== null, campaign, status, stage, lostReason, lostNote)

  return (
    <div role="region" aria-label="Change selected customers" style={{ display: 'flex', flexWrap: 'wrap', alignItems: 'center', gap: 8, margin: '0 0 12px', padding: '10px 12px', border: '1.5px solid var(--hf-border)', borderRadius: 8, background: 'var(--hf-surface)' }}>
      <strong style={{ fontSize: 13 }}>{selected.size} selected</strong>
      <select aria-label="Bulk action" value={action} onChange={e => { setAction(e.target.value as BulkAction); setMessage(''); setConfirming(false) }}>
        {BULK_ACTIONS.map(a => <option key={a.id} value={a.id}>{a.label}</option>)}
      </select>
      {action === 'SET_STAGE' ? (
        <>
          <select aria-label="Bulk stage" value={stage} onChange={e => setStage(e.target.value)}>
            <option value="">Choose a stage</option>
            {STAGES.map(t => <option key={t} value={t}>{STAGE_LABEL[t]}</option>)}
          </select>
          {stage === 'LOST' && (
            <>
              <select aria-label="Bulk lost reason" value={lostReason} onChange={e => setLostReason(e.target.value)}>
                <option value="">Why were they lost?</option>
                {LOST_REASONS.map(r => <option key={r.id} value={r.id}>{r.label}</option>)}
              </select>
              <input aria-label="Bulk lost note" placeholder="Note" maxLength={500} value={lostNote} onChange={e => setLostNote(e.target.value)} />
            </>
          )}
        </>
      ) : action === 'SET_STATUS' ? (
        <select aria-label="Bulk status" value={status} onChange={e => { setStatus(e.target.value); setConfirming(false) }}>
          <option value="">Choose a status</option>
          {STATUS_CHOICES.map(t => <option key={t.id} value={t.id}>{t.label}</option>)}
        </select>
      ) : action === 'ADD_TO_CAMPAIGN' ? (
        <select aria-label="Bulk campaign" value={campaign} onChange={e => setCampaign(e.target.value)}>
          <option value="">Choose a campaign</option>
          {campaignChoices(campaigns.data ?? []).map(c => <option key={c.id} value={c.id}>{campaignLabel(c)}</option>)}
        </select>
      ) : action !== 'ASSIGN_OWNER' ? (
        <select aria-label="Bulk tag" value={tag} onChange={e => setTag(e.target.value)}>
          <option value="">Choose a tag</option>
          {tags.map(t => <option key={t.tag} value={t.tag}>{t.tag}</option>)}
        </select>
      ) : (
        <select aria-label="Bulk owner" value={owner ?? '__none__'} onChange={e => setOwner(e.target.value === '__none__' ? null : e.target.value)}>
          <option value="__none__">Choose an owner</option>
          <option value="">Nobody</option>
          {(users.data ?? []).map(u => <option key={u.id} value={u.id}>{userName(u)}</option>)}
        </select>
      )}
      {confirming ? (
        <>
          <span role="alert" style={{ fontSize: 13 }}>{confirmText(selected.size)}</span>
          <button type="button" disabled={run.isPending} onClick={() => { setConfirming(false); setMessage(''); run.mutate() }}>Yes, block them</button>
          <button type="button" onClick={() => setConfirming(false)}>Cancel</button>
        </>
      ) : (
        <button type="button" disabled={!!problem || run.isPending} title={problem ?? undefined}
          onClick={() => { setMessage(''); if (needsConfirm(action, status)) setConfirming(true); else run.mutate() }}>
          {run.isPending ? 'Working…' : 'Apply'}
        </button>
      )}
      {canDelete && !deleting && <button type="button" disabled={del.isPending} onClick={() => { setMessage(''); setDeleting(true) }}>Delete…</button>}
      {deleting && (
        <>
          <span role="alert" style={{ fontSize: 13 }}>{deleteConfirmText(selected.size)}</span>
          <button type="button" disabled={del.isPending} onClick={() => del.mutate()}>{del.isPending ? 'Deleting…' : 'Yes, delete them'}</button>
          <button type="button" onClick={() => setDeleting(false)}>Cancel</button>
        </>
      )}
      <button type="button" onClick={() => { setMessage(''); onClear() }}>Clear</button>
      {message && <span role="status" style={{ fontSize: 13 }}>{message}</span>}
    </div>
  )
}
