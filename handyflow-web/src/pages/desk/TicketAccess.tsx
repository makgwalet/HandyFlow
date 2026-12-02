// Access tab on a ticket (staff): which team handles it, and whether it is confidential.
import { useEffect, useState } from 'react'
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query'
import { Lock } from 'lucide-react'
import { apiClient } from '../../api/client'
import { usePermission } from '../../hooks/usePermission'
import { UserPicker } from './UserPicker'
import { RESTRICTION_LABELS, validateRestriction, restrictionLabel } from './desk.logic'

interface Team { id: string; name: string; active: boolean }
interface Restriction { restricted: boolean; category: string | null; accessList: { userId: string; name: string }[]; canChange: boolean }
interface LogEntry { userName: string; action: string; at: string }

const sel: React.CSSProperties = { padding: '8px 10px', border: '1.5px solid var(--hf-border)', borderRadius: 8, fontSize: 13, background: 'var(--hf-surface)' }
const btn: React.CSSProperties = { padding: '8px 14px', borderRadius: 8, border: 'none', background: 'var(--hf-primary)', color: 'var(--hf-text-on-solid)', fontWeight: 600, fontSize: 13, cursor: 'pointer' }
const h: React.CSSProperties = { margin: '0 0 6px', fontSize: 14, fontWeight: 800 }

export function TicketAccess({ ticketId, teamId }: { ticketId: string; teamId: string | null }) {
  const qc = useQueryClient()
  const mayManage = usePermission('DESK_MANAGE')
  const mayReadLog = usePermission('DESK_CONFIDENTIAL')
  const [team, setTeam] = useState(teamId ?? '')
  const [restricted, setRestricted] = useState(false)
  const [category, setCategory] = useState('')
  const [access, setAccess] = useState<string[]>([])
  const [msg, setMsg] = useState('')
  const [err, setErr] = useState('')

  const { data: teams = [] } = useQuery<Team[]>({
    queryKey: ['desk-teams'],
    queryFn: async () => { const r = await apiClient.get('/api/v1/desk/teams'); return r.data?.data ?? r.data },
  })
  const { data: r } = useQuery<Restriction>({
    queryKey: ['desk-restriction', ticketId],
    queryFn: async () => { const x = await apiClient.get(`/api/v1/desk/tickets/${ticketId}/restriction`); return x.data?.data ?? x.data },
  })
  const { data: log = [] } = useQuery<LogEntry[]>({
    queryKey: ['desk-access-log', ticketId], enabled: mayReadLog && !!r?.restricted,
    queryFn: async () => { const x = await apiClient.get(`/api/v1/desk/tickets/${ticketId}/access-log`); return x.data?.data ?? x.data },
  })
  useEffect(() => {
    if (!r) return
    setRestricted(r.restricted); setCategory(r.category ?? ''); setAccess(r.accessList.map(a => a.userId))
  }, [r])

  const fail = (e: any) => { setMsg(''); setErr(e?.response?.data?.message ?? 'Could not save. Please try again.') }
  const saveTeam = useMutation({
    mutationFn: () => apiClient.post(`/api/v1/desk/tickets/${ticketId}/team`, { teamId: team || null }),
    onSuccess: () => { setErr(''); setMsg('Team saved.'); qc.invalidateQueries({ queryKey: ['desk-ticket', ticketId] }); qc.invalidateQueries({ queryKey: ['desk-tickets'] }) },
    onError: fail,
  })
  const saveRestriction = useMutation({
    mutationFn: () => apiClient.put(`/api/v1/desk/tickets/${ticketId}/restriction`, { restricted, category: restricted ? category : null, accessUserIds: restricted ? access : [] }),
    onSuccess: () => { setErr(''); setMsg('Saved.'); qc.invalidateQueries({ queryKey: ['desk-restriction', ticketId] }); qc.invalidateQueries({ queryKey: ['desk-tickets'] }) },
    onError: fail,
  })
  const trySaveRestriction = () => {
    const problem = validateRestriction(restricted, category, access.length)
    if (problem) { setMsg(''); setErr(problem); return }
    setErr(''); saveRestriction.mutate()
  }
  const canChange = !!r?.canChange && mayManage

  return (
    <div style={{ padding: '4px 0' }}>
      {msg && <div role="status" style={{ marginBottom: 10, color: 'var(--hf-success-text-strong)', fontSize: 13 }}>{msg}</div>}
      {err && <div role="alert" style={{ marginBottom: 10, color: 'var(--hf-danger-text)', fontSize: 13 }}>{err}</div>}

      <h4 style={h}>Team</h4>
      <p style={{ margin: '0 0 8px', fontSize: 12, color: 'var(--hf-text-muted)' }}>Everyone in the team can see this ticket (unless it is confidential).</p>
      <div style={{ display: 'flex', gap: 8, marginBottom: 22 }}>
        <select aria-label="Team" style={sel} value={team} disabled={!mayManage} onChange={e => setTeam(e.target.value)}>
          <option value="">No team</option>
          {teams.filter(t => t.active || t.id === teamId).map(t => <option key={t.id} value={t.id}>{t.name}</option>)}
        </select>
        {mayManage && <button style={{ ...btn, opacity: saveTeam.isPending ? 0.6 : 1 }} disabled={saveTeam.isPending} onClick={() => saveTeam.mutate()}>Save team</button>}
      </div>

      <h4 style={{ ...h, display: 'flex', gap: 6, alignItems: 'center' }}><Lock size={14} /> Confidential</h4>
      <p style={{ margin: '0 0 8px', fontSize: 12, color: 'var(--hf-text-muted)' }}>
        For HR, payroll, legal or other sensitive matters. A confidential ticket is seen only by whoever raised it, the assigned agent, the people named below,
        and staff given confidential-ticket access. Managers and teams do not see it, and it is never mailed to the shared company inbox.
      </p>
      {r?.restricted && <div style={{ fontWeight: 700, fontSize: 13, marginBottom: 8 }}>{restrictionLabel(r.category)}</div>}
      <label style={{ display: 'flex', gap: 8, alignItems: 'center', fontSize: 13, marginBottom: 10 }}>
        <input type="checkbox" checked={restricted} disabled={!canChange} onChange={e => setRestricted(e.target.checked)} />
        This ticket is confidential
      </label>
      {restricted && (
        <>
          <select aria-label="Confidential category" style={{ ...sel, marginBottom: 10 }} disabled={!canChange} value={category} onChange={e => setCategory(e.target.value)}>
            <option value="">Category...</option>
            {Object.entries(RESTRICTION_LABELS).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
          </select>
          <div style={{ fontSize: 12, fontWeight: 700, marginBottom: 6 }}>Also allow</div>
          {canChange
            ? <UserPicker label="People allowed to see this ticket" selected={access} onChange={setAccess} />
            : <div style={{ fontSize: 13 }}>{r?.accessList.length ? r.accessList.map(a => a.name).join(', ') : 'Nobody else is named.'}</div>}
        </>
      )}
      {canChange && <div style={{ marginTop: 12 }}><button style={{ ...btn, opacity: saveRestriction.isPending ? 0.6 : 1 }} disabled={saveRestriction.isPending} onClick={trySaveRestriction}>Save</button></div>}
      {!canChange && r && <p style={{ fontSize: 12, color: 'var(--hf-text-faint)' }}>Only the person who raised or holds this ticket, or someone with confidential-ticket access, can change this.</p>}

      {mayReadLog && r?.restricted && (
        <div style={{ marginTop: 22 }}>
          <h4 style={h}>Who has opened it</h4>
          {log.length === 0 ? <div style={{ fontSize: 12, color: 'var(--hf-text-muted)' }}>Nobody yet.</div>
            : log.map((l, i) => <div key={i} style={{ fontSize: 12, padding: '3px 0' }}>{l.userName} · {l.action === 'DOWNLOAD' ? 'downloaded a file' : 'opened it'} · {new Date(l.at).toLocaleString()}</div>)}
        </div>
      )}
    </div>
  )
}
