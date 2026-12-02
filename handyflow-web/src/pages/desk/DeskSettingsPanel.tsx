// Desk > Settings (DESK_ADMIN): operating profile, priority grid, customer portal link.
import { useEffect, useState } from 'react'
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query'
import { Copy } from 'lucide-react'
import { apiClient } from '../../api/client'
import { LEVELS, PRIORITIES, PROFILE_LABELS, TYPE_LABELS, levelLabel, portalSubmitUrl, type MatrixCell } from './desk.logic'

interface DeskSettings { operatingProfile: string; ticketTypes: string[]; portalSlug: string | null }

const box: React.CSSProperties = { background: 'var(--hf-surface)', border: '1px solid var(--hf-border)', borderRadius: 12, padding: '18px 20px', marginBottom: 18 }
const sel: React.CSSProperties = { padding: '8px 10px', border: '1.5px solid var(--hf-border)', borderRadius: 8, fontSize: 13, background: 'var(--hf-surface)' }
const btn: React.CSSProperties = { padding: '9px 16px', borderRadius: 8, border: 'none', background: 'var(--hf-primary)', color: 'var(--hf-text-on-solid)', fontWeight: 600, fontSize: 13, cursor: 'pointer' }
const h: React.CSSProperties = { margin: '0 0 6px', fontSize: 15, fontWeight: 800 }
const hint: React.CSSProperties = { margin: '0 0 14px', fontSize: 13, color: 'var(--hf-text-muted)' }

export function DeskSettingsPanel() {
  const qc = useQueryClient()
  const [profile, setProfile] = useState('')
  const [grid, setGrid] = useState<MatrixCell[]>([])
  const [msg, setMsg] = useState('')
  const [err, setErr] = useState('')

  const { data: settings } = useQuery<DeskSettings>({
    queryKey: ['desk-settings'],
    queryFn: async () => { const r = await apiClient.get('/api/v1/desk/settings'); return r.data?.data ?? r.data },
  })
  const { data: matrix } = useQuery<MatrixCell[]>({
    queryKey: ['desk-matrix'],
    queryFn: async () => { const r = await apiClient.get('/api/v1/desk/priority-matrix'); return r.data?.data ?? r.data },
  })
  useEffect(() => { if (settings) setProfile(settings.operatingProfile) }, [settings])
  useEffect(() => { if (matrix) setGrid(matrix) }, [matrix])

  const fail = (e: any) => { setMsg(''); setErr(e?.response?.data?.message ?? 'Could not save. Please try again.') }

  const saveProfile = useMutation({
    mutationFn: () => apiClient.put('/api/v1/desk/settings', { operatingProfile: profile }),
    onSuccess: () => { setErr(''); setMsg('Profile saved.'); qc.invalidateQueries({ queryKey: ['desk-settings'] }) },
    onError: fail,
  })
  const saveGrid = useMutation({
    mutationFn: () => apiClient.put('/api/v1/desk/priority-matrix', grid),
    onSuccess: () => { setErr(''); setMsg('Priority grid saved.'); qc.invalidateQueries({ queryKey: ['desk-matrix'] }) },
    onError: fail,
  })

  const setCell = (impact: string, urgency: string, priority: string) =>
    setGrid(g => g.map(c => (c.impact === impact && c.urgency === urgency ? { ...c, priority } : c)))
  const cellValue = (impact: string, urgency: string) => grid.find(c => c.impact === impact && c.urgency === urgency)?.priority ?? 'NORMAL'

  const url = portalSubmitUrl(window.location.origin, settings?.portalSlug)

  return (
    <div style={{ maxWidth: 760 }}>
      {msg && <div role="status" style={{ ...box, background: 'var(--hf-success-soft)', color: 'var(--hf-success-text-strong)', padding: '10px 16px' }}>{msg}</div>}
      {err && <div role="alert" style={{ ...box, background: 'var(--hf-danger-soft)', color: 'var(--hf-danger-text)', padding: '10px 16px' }}>{err}</div>}

      <div style={box}>
        <h3 style={h}>How your company runs Desk</h3>
        <p style={hint}>The profile decides which ticket types staff can choose. Existing tickets keep their type.</p>
        <div style={{ display: 'flex', gap: 10, alignItems: 'center', flexWrap: 'wrap' }}>
          <select aria-label="Operating profile" style={sel} value={profile} onChange={e => setProfile(e.target.value)}>
            {Object.entries(PROFILE_LABELS).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
          </select>
          <button style={{ ...btn, opacity: saveProfile.isPending ? 0.6 : 1 }} disabled={saveProfile.isPending || !profile} onClick={() => saveProfile.mutate()}>Save profile</button>
        </div>
        {settings && (
          <p style={{ ...hint, margin: '12px 0 0' }}>
            Ticket types now offered: {settings.ticketTypes.map(t => TYPE_LABELS[t] ?? t).join(', ')}.
          </p>
        )}
      </div>

      <div style={box}>
        <h3 style={h}>Priority grid</h3>
        <p style={hint}>When staff set impact and urgency, the priority comes from this grid. Using a different priority needs a written reason, which is kept on the ticket.</p>
        <table style={{ borderCollapse: 'collapse', fontSize: 13 }}>
          <thead>
            <tr>
              <th style={{ padding: '6px 10px', textAlign: 'left' }}>Impact \ Urgency</th>
              {LEVELS.map(u => <th key={u} style={{ padding: '6px 10px' }}>{levelLabel(u)}</th>)}
            </tr>
          </thead>
          <tbody>
            {LEVELS.map(i => (
              <tr key={i}>
                <th scope="row" style={{ padding: '6px 10px', textAlign: 'left' }}>{levelLabel(i)}</th>
                {LEVELS.map(u => (
                  <td key={u} style={{ padding: 4 }}>
                    <select aria-label={`Impact ${levelLabel(i)}, urgency ${levelLabel(u)}`} style={sel} value={cellValue(i, u)} onChange={e => setCell(i, u, e.target.value)}>
                      {PRIORITIES.map(p => <option key={p} value={p}>{p}</option>)}
                    </select>
                  </td>
                ))}
              </tr>
            ))}
          </tbody>
        </table>
        <div style={{ marginTop: 14 }}>
          <button style={{ ...btn, opacity: saveGrid.isPending ? 0.6 : 1 }} disabled={saveGrid.isPending || grid.length === 0} onClick={() => saveGrid.mutate()}>Save grid</button>
        </div>
        <p style={{ ...hint, margin: '12px 0 0' }}>Changing the grid does not change tickets that already exist, and does not move their SLA deadlines.</p>
      </div>

      <div style={box}>
        <h3 style={h}>Customer portal</h3>
        <p style={hint}>Share this address so customers can log a request without signing in. Requests arrive as normal priority for staff to triage.</p>
        {url ? (
          <div style={{ display: 'flex', gap: 8, alignItems: 'center', flexWrap: 'wrap' }}>
            <code style={{ background: 'var(--hf-surface-muted)', padding: '8px 12px', borderRadius: 8, fontSize: 13, wordBreak: 'break-all' }}>{url}</code>
            <button style={{ ...btn, display: 'inline-flex', gap: 6, alignItems: 'center' }} onClick={() => { navigator.clipboard.writeText(url); setErr(''); setMsg('Link copied.') }}>
              <Copy size={13} /> Copy
            </button>
          </div>
        ) : (
          <div style={{ fontSize: 13, color: 'var(--hf-text-muted)' }}>Your company has no portal address (slug) yet, so customers cannot use the public form.</div>
        )}
      </div>
    </div>
  )
}
