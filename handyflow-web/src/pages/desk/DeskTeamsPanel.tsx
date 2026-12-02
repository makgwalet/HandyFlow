// Desk > Teams (DESK_ADMIN): groups of staff. A ticket assigned to a team is visible to its members.
import { useState } from 'react'
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query'
import { apiClient } from '../../api/client'
import { UserPicker } from './UserPicker'
import { validateTeam } from './desk.logic'

interface Team { id: string; name: string; active: boolean; members: { userId: string; name: string }[] }

const box: React.CSSProperties = { background: 'var(--hf-surface)', border: '1px solid var(--hf-border)', borderRadius: 12, padding: '16px 20px', marginBottom: 14 }
const inp: React.CSSProperties = { padding: '8px 10px', border: '1.5px solid var(--hf-border)', borderRadius: 8, fontSize: 13, background: 'var(--hf-surface)' }
const btn: React.CSSProperties = { padding: '8px 14px', borderRadius: 8, border: 'none', background: 'var(--hf-primary)', color: 'var(--hf-text-on-solid)', fontWeight: 600, fontSize: 13, cursor: 'pointer' }

export function DeskTeamsPanel() {
  const qc = useQueryClient()
  const [editing, setEditing] = useState<{ id: string | null; name: string; active: boolean; members: string[] } | null>(null)
  const [err, setErr] = useState('')
  const { data: teams = [] } = useQuery<Team[]>({
    queryKey: ['desk-teams'],
    queryFn: async () => { const r = await apiClient.get('/api/v1/desk/teams'); return r.data?.data ?? r.data },
  })
  const save = useMutation({
    mutationFn: () => {
      const body = { name: editing!.name.trim(), active: editing!.active, memberIds: editing!.members }
      return editing!.id ? apiClient.put(`/api/v1/desk/teams/${editing!.id}`, body) : apiClient.post('/api/v1/desk/teams', body)
    },
    onSuccess: () => { setEditing(null); setErr(''); qc.invalidateQueries({ queryKey: ['desk-teams'] }) },
    onError: (e: any) => setErr(e?.response?.data?.message ?? 'Could not save the team.'),
  })
  const trySave = () => {
    const problem = editing ? validateTeam(editing.name) : null
    if (problem) { setErr(problem); return }
    setErr(''); save.mutate()
  }

  return (
    <div style={{ maxWidth: 760 }}>
      <p style={{ fontSize: 13, color: 'var(--hf-text-muted)', marginTop: 0 }}>
        A team is a group of staff who work a queue. When a ticket is put in a team, every member of that team can see it, even without the
        see-all-tickets permission. Confidential tickets are never opened by a team.
      </p>
      {teams.map(t => (
        <div key={t.id} style={box}>
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 10 }}>
            <div>
              <strong>{t.name}</strong>{!t.active && <span style={{ marginLeft: 8, fontSize: 11, color: 'var(--hf-text-faint)' }}>switched off</span>}
              <div style={{ fontSize: 12, color: 'var(--hf-text-muted)', marginTop: 3 }}>{t.members.length === 0 ? 'No members' : t.members.map(m => m.name).join(', ')}</div>
            </div>
            <button style={{ ...inp, cursor: 'pointer' }} onClick={() => { setErr(''); setEditing({ id: t.id, name: t.name, active: t.active, members: t.members.map(m => m.userId) }) }}>Edit</button>
          </div>
        </div>
      ))}
      {teams.length === 0 && !editing && <div style={{ ...box, fontSize: 13, color: 'var(--hf-text-muted)' }}>No teams yet.</div>}
      {editing ? (
        <div style={box}>
          {err && <div role="alert" style={{ marginBottom: 10, color: 'var(--hf-danger-text)', fontSize: 13 }}>{err}</div>}
          <div style={{ display: 'flex', gap: 10, alignItems: 'center', marginBottom: 10, flexWrap: 'wrap' }}>
            <input aria-label="Team name" style={{ ...inp, width: 240 }} value={editing.name} maxLength={100} placeholder="Team name" onChange={e => setEditing({ ...editing, name: e.target.value })} />
            <label style={{ fontSize: 13, display: 'flex', gap: 6, alignItems: 'center' }}>
              <input type="checkbox" checked={editing.active} onChange={e => setEditing({ ...editing, active: e.target.checked })} /> Active
            </label>
          </div>
          <UserPicker label="Team members" selected={editing.members} onChange={members => setEditing({ ...editing, members })} />
          <div style={{ display: 'flex', gap: 8, marginTop: 12 }}>
            <button style={{ ...btn, opacity: save.isPending ? 0.6 : 1 }} disabled={save.isPending} onClick={trySave}>Save team</button>
            <button style={{ ...inp, cursor: 'pointer' }} onClick={() => setEditing(null)}>Cancel</button>
          </div>
        </div>
      ) : (
        <button style={btn} onClick={() => { setErr(''); setEditing({ id: null, name: '', active: true, members: [] }) }}>Add team</button>
      )}
    </div>
  )
}
