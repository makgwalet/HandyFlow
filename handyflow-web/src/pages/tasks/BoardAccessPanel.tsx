// src/pages/tasks/BoardAccessPanel.tsx
//
// The Access tab of board settings: everyone in the company, or only chosen people. Administrators can always open a members-only
// board, and the log below shows when they did.
import { useEffect, useState } from 'react'
import { Lock, Users, Loader2 } from 'lucide-react'
import type { UserOption } from './tasks.types'
import { useAssignableUsers, useBoardAccess, useBoardAccessLog, useSaveBoardAccess } from './tasks.api'
import { accessProblem, boardAuditLabel, toggleId } from './tasks.logic'
import { btnPrimary } from './tasks.styles'
import { toast } from '../../store/toast.store'

export function BoardAccessPanel({ boardId }: { boardId: string }) {
  const accessQ = useBoardAccess(boardId)
  const logQ = useBoardAccessLog(boardId)
  const usersQ = useAssignableUsers()
  const save = useSaveBoardAccess(boardId)
  const [visibility, setVisibility] = useState<'COMPANY' | 'MEMBERS'>('COMPANY')
  const [ids, setIds] = useState<string[]>([])

  useEffect(() => {
    if (accessQ.data) { setVisibility(accessQ.data.visibility); setIds(accessQ.data.members.map(m => m.id)) }
  }, [accessQ.data])

  if (accessQ.isLoading) return <div style={{ padding: 16 }}><Loader2 size={16} className="hf-spin" /></div>
  if (accessQ.isError || !accessQ.data) return <div role="alert" style={{ color: 'var(--hf-danger-text)', fontSize: 13 }}>We couldn't load who can see this board.</div>

  const problem = accessProblem(visibility, ids)
  // People already on the board stay listed even if they have since been suspended, so an administrator can see and remove them.
  const known = new Map<string, UserOption>()
  for (const u of usersQ.data ?? []) known.set(u.id, u)
  for (const m of accessQ.data.members) if (!known.has(m.id)) known.set(m.id, m)
  const people = [...known.values()].sort((a, b) => a.name.localeCompare(b.name))

  const radio = (value: 'COMPANY' | 'MEMBERS', icon: React.ReactNode, title: string, hint: string) => (
    <label style={{ display: 'flex', gap: 10, alignItems: 'flex-start', padding: '10px 12px', borderRadius: 10, cursor: 'pointer',
      border: `1px solid ${visibility === value ? 'var(--hf-primary)' : 'var(--hf-border)'}` }}>
      <input type="radio" name="board-visibility" checked={visibility === value} onChange={() => setVisibility(value)} style={{ marginTop: 3 }} />
      <span><span style={{ display: 'flex', alignItems: 'center', gap: 6, fontWeight: 700, fontSize: 14, color: 'var(--hf-text)' }}>{icon}{title}</span>
        <span style={{ display: 'block', fontSize: 12, color: 'var(--hf-text-muted)', marginTop: 2 }}>{hint}</span></span>
    </label>
  )

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: 14 }}>
      {radio('COMPANY', <Users size={14} />, 'Everyone who can use Tasks', 'Anyone with access to Tasks can see this board and its tasks.')}
      {radio('MEMBERS', <Lock size={14} />, 'Only chosen people', 'Only the people you choose, and administrators, can see this board and its tasks. Administrators opening it is recorded.')}

      {visibility === 'MEMBERS' && (
        <fieldset style={{ border: '1px solid var(--hf-border)', borderRadius: 10, padding: '8px 12px', margin: 0 }}>
          <legend style={{ fontSize: 12, color: 'var(--hf-text-muted)', padding: '0 4px' }}>Members ({ids.length})</legend>
          <div style={{ maxHeight: 220, overflowY: 'auto' }}>
            {people.map(u => (
              <label key={u.id} style={{ display: 'flex', gap: 8, alignItems: 'center', padding: '5px 0', fontSize: 13, color: 'var(--hf-text)', cursor: 'pointer' }}>
                <input type="checkbox" checked={ids.includes(u.id)} onChange={() => setIds(toggleId(ids, u.id))} />{u.name}
              </label>
            ))}
          </div>
        </fieldset>
      )}
      {problem && <div role="alert" style={{ fontSize: 12, color: 'var(--hf-danger-text)' }}>{problem}</div>}

      <div style={{ display: 'flex', justifyContent: 'flex-end' }}>
        <button type="button" style={{ ...btnPrimary, opacity: problem ? 0.5 : 1 }} disabled={!!problem || save.isPending}
          onClick={() => save.mutate({ visibility, memberIds: visibility === 'MEMBERS' ? ids : [] }, { onSuccess: () => toast.success('Board access saved') })}>Save access</button>
      </div>

      <div>
        <div style={{ fontSize: 13, fontWeight: 700, color: 'var(--hf-text)', margin: '6px 0' }}>Access log</div>
        {(logQ.data ?? []).length === 0
          ? <div style={{ fontSize: 12, color: 'var(--hf-text-faint)' }}>Nothing recorded yet.</div>
          : (logQ.data ?? []).map(l => (
            <div key={l.id} style={{ display: 'flex', justifyContent: 'space-between', gap: 10, padding: '6px 0', borderBottom: '1px solid var(--hf-border-subtle)', fontSize: 12 }}>
              <span><b>{l.userName}</b> {boardAuditLabel(l.kind).toLowerCase()}{l.kind === 'ACCESS_CHANGED' && l.detail ? `: ${l.detail}` : ''}</span>
              <span style={{ color: 'var(--hf-text-faint)', whiteSpace: 'nowrap' }}>{new Date(l.createdAt).toLocaleString()}</span>
            </div>))}
      </div>
    </div>
  )
}
