// Desk > Settings (DESK_ADMIN): operating profile, priority grid, customer portal link.
import { useEffect, useState } from 'react'
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query'
import { Copy } from 'lucide-react'
import { apiClient } from '../../api/client'
import { DeskUsagePanel } from './DeskUsagePanel'
import { LEVELS, PRIORITIES, PROFILE_LABELS, TYPE_LABELS, DAY_CODES, DAY_LABELS, levelLabel, portalSubmitUrl, toggleDay, validateCalendar, validateRules, validateTicketSettings, exampleTicketNumber, REOPEN_SLA_LABELS, CLOCK_LABELS, TARGET_LABELS, type MatrixCell, type BusinessCalendar, type EscalationRule } from './desk.logic'

interface DeskSettings {
  operatingProfile: string; ticketTypes: string[]; portalSlug: string | null
  ticketPrefix: string; exampleTicketNumber: string; reopenWindowDays: number; reopenSlaPolicy: string
}

const box: React.CSSProperties = { background: 'var(--hf-surface)', border: '1px solid var(--hf-border)', borderRadius: 12, padding: '18px 20px', marginBottom: 18 }
const sel: React.CSSProperties = { padding: '8px 10px', border: '1.5px solid var(--hf-border)', borderRadius: 8, fontSize: 13, background: 'var(--hf-surface)' }
const btn: React.CSSProperties = { padding: '9px 16px', borderRadius: 8, border: 'none', background: 'var(--hf-primary)', color: 'var(--hf-text-on-solid)', fontWeight: 600, fontSize: 13, cursor: 'pointer' }
const h: React.CSSProperties = { margin: '0 0 6px', fontSize: 15, fontWeight: 800 }
const hint: React.CSSProperties = { margin: '0 0 14px', fontSize: 13, color: 'var(--hf-text-muted)' }

export function DeskSettingsPanel() {
  const qc = useQueryClient()
  const [profile, setProfile] = useState('')
  const [prefix, setPrefix] = useState('HD')
  const [windowDays, setWindowDays] = useState(7)
  const [slaPolicy, setSlaPolicy] = useState('RESTART')
  const [grid, setGrid] = useState<MatrixCell[]>([])
  const [cal, setCal] = useState<BusinessCalendar | null>(null)
  const [rules, setRules] = useState<EscalationRule[]>([])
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
  useEffect(() => {
    if (!settings) return
    setProfile(settings.operatingProfile)
    setPrefix(settings.ticketPrefix ?? 'HD'); setWindowDays(settings.reopenWindowDays ?? 7); setSlaPolicy(settings.reopenSlaPolicy ?? 'RESTART')
  }, [settings])
  useEffect(() => { if (matrix) setGrid(matrix) }, [matrix])
  const { data: calendar } = useQuery<BusinessCalendar>({
    queryKey: ['desk-calendar'],
    queryFn: async () => { const r = await apiClient.get('/api/v1/desk/calendar'); return r.data?.data ?? r.data },
  })
  useEffect(() => { if (calendar) setCal(calendar) }, [calendar])
  const saveCal = useMutation({
    mutationFn: () => apiClient.put('/api/v1/desk/calendar', cal),
    onSuccess: () => { setErr(''); setMsg('Calendar saved.'); qc.invalidateQueries({ queryKey: ['desk-calendar'] }) },
    onError: fail,
  })
  const trySaveCal = () => {
    if (!cal) return
    const problem = validateCalendar(cal)
    if (problem) { setMsg(''); setErr(problem); return }
    setErr(''); saveCal.mutate()
  }
  const { data: ruleData } = useQuery<EscalationRule[]>({
    queryKey: ['desk-escalation-rules'],
    queryFn: async () => { const r = await apiClient.get('/api/v1/desk/escalation-rules'); return r.data?.data ?? r.data },
  })
  useEffect(() => { if (ruleData) setRules(ruleData) }, [ruleData])
  const saveRules = useMutation({
    mutationFn: () => apiClient.put('/api/v1/desk/escalation-rules', rules),
    onSuccess: () => { setErr(''); setMsg('Warning rules saved.'); qc.invalidateQueries({ queryKey: ['desk-escalation-rules'] }) },
    onError: fail,
  })
  const trySaveRules = () => {
    const problem = validateRules(rules)
    if (problem) { setMsg(''); setErr(problem); return }
    setErr(''); saveRules.mutate()
  }
  const patchRule = (i: number, p: Partial<EscalationRule>) => setRules(rs => rs.map((r, j) => (j === i ? { ...r, ...p } : r)))

  const patchCal = (p: Partial<BusinessCalendar>) => setCal(c => (c ? { ...c, ...p } : c))


  function fail(e: any) { setMsg(''); setErr(e?.response?.data?.message ?? 'Could not save. Please try again.') }

  const saveTickets = useMutation({
    mutationFn: () => apiClient.put('/api/v1/desk/settings', {
      operatingProfile: settings?.operatingProfile ?? profile, ticketPrefix: prefix.trim(), reopenWindowDays: windowDays, reopenSlaPolicy: slaPolicy,
    }),
    onSuccess: () => { setErr(''); setMsg('Ticket numbers and reopening saved.'); qc.invalidateQueries({ queryKey: ['desk-settings'] }) },
    onError: fail,
  })
  const trySaveTickets = () => {
    const problem = validateTicketSettings(prefix, windowDays)
    if (problem) { setMsg(''); setErr(problem); return }
    setErr(''); saveTickets.mutate()
  }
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

      <DeskUsagePanel />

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
        <h3 style={h}>Ticket numbers and reopening</h3>
        <p style={hint}>
          New tickets are numbered like {exampleTicketNumber(prefix, new Date().getFullYear()) ?? 'HD-2026-000123'}. Tickets that already have a number keep it,
          and a number is never used twice. A customer reply on a resolved ticket reopens it for the number of days below; after that, or when the ticket is closed,
          a new linked follow-up ticket is created instead.
        </p>
        <div style={{ display: 'flex', gap: 14, flexWrap: 'wrap', alignItems: 'flex-end', marginBottom: 12 }}>
          <label style={{ fontSize: 12 }}>Ticket prefix<br /><input aria-label="Ticket prefix" style={{ ...sel, width: 90, textTransform: 'uppercase' }} value={prefix} maxLength={6} onChange={e => setPrefix(e.target.value)} /></label>
          <label style={{ fontSize: 12 }}>Reopening window (days)<br /><input aria-label="Reopening window in days" type="number" min={0} max={90} style={{ ...sel, width: 90 }} value={windowDays} onChange={e => setWindowDays(Number(e.target.value))} /></label>
          <label style={{ fontSize: 12 }}>When reopened<br />
            <select aria-label="Reopen SLA policy" style={sel} value={slaPolicy} onChange={e => setSlaPolicy(e.target.value)}>
              {Object.entries(REOPEN_SLA_LABELS).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
            </select>
          </label>
          <button style={{ ...btn, opacity: saveTickets.isPending ? 0.6 : 1 }} disabled={saveTickets.isPending || !settings} onClick={trySaveTickets}>Save</button>
        </div>
        <p style={{ ...hint, margin: 0 }}>A window of 0 means resolved tickets are never reopened by a reply; the customer gets a follow-up ticket instead.</p>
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

      {cal && (
        <div style={box}>
          <h3 style={h}>Working hours for SLA clocks</h3>
          <p style={hint}>
            When this is on, new tickets and priority changes count only working time towards first-response and resolution deadlines.
            Tickets that already exist keep their deadlines. Public holidays you list here are skipped.
          </p>
          <label style={{ display: 'flex', gap: 8, alignItems: 'center', fontSize: 14, marginBottom: 14 }}>
            <input type="checkbox" checked={cal.useBusinessHours} onChange={e => patchCal({ useBusinessHours: e.target.checked })} />
            Count working hours only
          </label>
          <div style={{ display: 'flex', gap: 12, flexWrap: 'wrap', marginBottom: 14 }}>
            <label style={{ fontSize: 12 }}>Opens<br /><input aria-label="Opens" type="time" style={sel} value={cal.workStart} onChange={e => patchCal({ workStart: e.target.value })} /></label>
            <label style={{ fontSize: 12 }}>Closes<br /><input aria-label="Closes" type="time" style={sel} value={cal.workEnd} onChange={e => patchCal({ workEnd: e.target.value })} /></label>
            <label style={{ fontSize: 12 }}>Time zone<br /><input aria-label="Time zone" style={{ ...sel, width: 200 }} value={cal.timeZone} onChange={e => patchCal({ timeZone: e.target.value })} /></label>
          </div>
          <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap', marginBottom: 16 }}>
            {DAY_CODES.map(d => (
              <label key={d} style={{ fontSize: 13, display: 'flex', gap: 4, alignItems: 'center' }}>
                <input type="checkbox" checked={cal.workDays.includes(d)} onChange={() => patchCal({ workDays: toggleDay(cal.workDays, d) })} />{DAY_LABELS[d]}
              </label>
            ))}
          </div>
          <div style={{ fontSize: 12, fontWeight: 700, marginBottom: 6 }}>Public holidays</div>
          {cal.holidays.map((hol, i) => (
            <div key={i} style={{ display: 'flex', gap: 8, marginBottom: 6 }}>
              <input aria-label="Holiday date" type="date" style={sel} value={hol.date} onChange={e => patchCal({ holidays: cal.holidays.map((x, j) => (j === i ? { ...x, date: e.target.value } : x)) })} />
              <input aria-label="Holiday name" style={{ ...sel, flex: 1 }} value={hol.name} maxLength={120} onChange={e => patchCal({ holidays: cal.holidays.map((x, j) => (j === i ? { ...x, name: e.target.value } : x)) })} />
              <button style={{ ...sel, cursor: 'pointer' }} onClick={() => patchCal({ holidays: cal.holidays.filter((_, j) => j !== i) })}>Remove</button>
            </div>
          ))}
          <div style={{ display: 'flex', gap: 8, marginTop: 10 }}>
            <button style={{ ...sel, cursor: 'pointer' }} onClick={() => patchCal({ holidays: [...cal.holidays, { date: '', name: '' }] })}>Add holiday</button>
            <button style={{ ...btn, opacity: saveCal.isPending ? 0.6 : 1 }} disabled={saveCal.isPending} onClick={trySaveCal}>Save calendar</button>
          </div>
        </div>
      )}

      <div style={box}>
        <h3 style={h}>SLA warnings</h3>
        <p style={hint}>
          Email someone before a ticket misses its deadline. Each rule fires once per ticket when that share of the first-response or
          resolution time has been used. With no rules, no warnings are sent. Missed deadlines are always recorded on the ticket.
        </p>
        {rules.map((r, i) => (
          <div key={i} style={{ display: 'flex', gap: 8, marginBottom: 8, flexWrap: 'wrap', alignItems: 'center' }}>
            <select aria-label="Clock" style={sel} value={r.clock} onChange={e => patchRule(i, { clock: e.target.value })}>
              {Object.entries(CLOCK_LABELS).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
            </select>
            <span style={{ fontSize: 13 }}>at</span>
            <input aria-label="Percent used" type="number" min={1} max={99} style={{ ...sel, width: 70 }} value={r.percent}
              onChange={e => patchRule(i, { percent: Number(e.target.value) })} />
            <span style={{ fontSize: 13 }}>% used, tell</span>
            <select aria-label="Who to tell" style={sel} value={r.notifyTarget} onChange={e => patchRule(i, { notifyTarget: e.target.value })}>
              {Object.entries(TARGET_LABELS).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
            </select>
            <button style={{ ...sel, cursor: 'pointer' }} onClick={() => setRules(rs => rs.filter((_, j) => j !== i))}>Remove</button>
          </div>
        ))}
        <div style={{ display: 'flex', gap: 8, marginTop: 10 }}>
          <button style={{ ...sel, cursor: 'pointer' }} onClick={() => setRules(rs => [...rs, { clock: 'RESOLUTION', percent: 80, notifyTarget: 'ASSIGNEE' }])}>Add warning</button>
          <button style={{ ...btn, opacity: saveRules.isPending ? 0.6 : 1 }} disabled={saveRules.isPending} onClick={trySaveRules}>Save warnings</button>
        </div>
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
