// src/pages/support/AdminSupportPage.tsx — looking into a customer's company: a session with a ticket, emergency access with two people, and the log of both.
import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { adminApi } from '../../api/client'
import { Area, Btn, Choice, Facts, Head, Row, Tag, Text, Ticks, Wrong } from '../../components/kit'
import { card, muted, unwrap, useDo, when } from '../../components/kit.shared'
import { authStore } from '../../store/auth'

interface Session {
  id: string; kind: 'SUPPORT' | 'EMERGENCY'; state: 'ASKED' | 'OPEN' | 'REFUSED' | 'ENDED'; tenantName: string; tenantSlug: string; staffId: string; staffEmail: string; ticket: string | null; reason: string | null; modules: string[]; shows: string[]
  minutes: number; askedAt: string; startedAt: string | null; expiresAt: string | null; endedAt: string | null; endedBy: string | null; approvedEmail: string | null; refusedReason: string | null; toldAt: string | null; toldTo: number; tellProblem: string | null
  reviewDue: string | null; reviewedEmail: string | null; reviewedAt: string | null; reviewNotes: string | null; open: boolean
}
interface Look { module: string | null; path: string; times: number; last: string; refused: string | null }
const KEY = 'support-sessions', S = '/support-sessions'
const SHOWS: [string, string][] = [['HEALTH', 'Health records'], ['PAYROLL', 'Pay'], ['IDENTITY', 'Identity and bank numbers']]
const nameOf = (m: string) => m === 'core' ? 'Company, people and settings' : m.replace(/[-_]/g, ' ')

export function AdminSupportPage() {
  const [form, setForm] = useState<'SUPPORT' | 'EMERGENCY' | null>(null)
  const q = useQuery({ queryKey: [KEY], refetchInterval: 20_000, queryFn: async () => unwrap<Session[]>(await adminApi.get(S)) })
  const mayOpen = authStore.can('ADMIN_TENANT_IMPERSONATE')
  return (
    <div>
      <Head title="Support sessions">Open a customer's company only for a ticket, and only the parts it is about. You can look and not change anything. The customer's owners get an email and see every address you open. Health records, pay and identity numbers stay hidden unless the customer allows them.</Head>
      {mayOpen && !form && <Row><Btn onClick={() => setForm('SUPPORT')}>Open a session</Btn><Btn tone="danger" onClick={() => setForm('EMERGENCY')}>Ask for emergency access</Btn></Row>}
      {form && <Ask kind={form} onClose={() => setForm(null)} />}
      <h3 style={{ color: '#F7FAFC' }}>Log</h3>
      {q.isError && <div style={card}><Wrong error={q.error} /></div>}
      {q.data?.length === 0 && <div style={card}>No sessions yet.</div>}
      {q.data?.map(s => <Line key={s.id} s={s} />)}
    </div>
  )
}

function Ask({ kind, onClose }: { kind: 'SUPPORT' | 'EMERGENCY'; onClose: () => void }) {
  const urgent = kind === 'EMERGENCY'
  const [slug, setSlug] = useState(''), [ticket, setTicket] = useState(''), [reason, setReason] = useState(''), [modules, setModules] = useState<string[]>([]), [shows, setShows] = useState<string[]>([]), [minutes, setMinutes] = useState('30')
  const parts = useQuery({ queryKey: ['support-modules'], queryFn: async () => unwrap<string[]>(await adminApi.get(`${S}/modules`)) })
  const go = useDo(KEY, () => adminApi.post(urgent ? `${S}/emergencies` : S, { tenantSlug: slug.trim(), reason, modules, minutes: Number(minutes), ...(urgent ? { shows } : { ticket }) }), onClose)
  return (
    <form style={{ ...card, marginTop: 14 }} onSubmit={e => { e.preventDefault(); go.mutate() }}>
      <h3 style={{ margin: '0 0 10px' }}>{urgent ? 'Ask for emergency access' : 'Open a session'}</h3>
      {urgent && <p style={muted}>Only for an incident that is happening now. Someone else must agree within an hour; the customer is told, and someone other than you reviews it within five working days.</p>}
      <Text label="Short name of the company (as in its address)" value={slug} onChange={setSlug} required />
      {!urgent && <Text label="Ticket" value={ticket} onChange={setTicket} required maxLength={60} />}
      <Area label={urgent ? 'What is happening, and why it cannot wait' : 'What you will look for'} hint="The customer reads this." value={reason} onChange={setReason} />
      <Ticks label="Parts of HandyFlow" chosen={modules} onChange={setModules} options={(parts.data ?? []).map(m => [m, nameOf(m)])} />
      {urgent && <Ticks label="Hidden data that you must see. Leave it empty when you can" chosen={shows} onChange={setShows} options={SHOWS} />}
      <Choice label="For how long" value={minutes} onChange={setMinutes} options={[['10', '10 minutes'], ['30', '30 minutes'], ['60', '60 minutes']]} />
      <Row><Btn type="submit" disabled={go.isPending}>{urgent ? 'Ask a second person' : 'Open the session'}</Btn><Btn tone="quiet" onClick={onClose}>Cancel</Btn></Row>
      <Wrong error={go.error} />
    </form>
  )
}

function Line({ s }: { s: Session }) {
  const me = authStore.get()?.adminId, mine = s.staffId === me, approves = authStore.can('ADMIN_EMERGENCY_APPROVE'), reads = approves || authStore.can('ADMIN_AUDIT_READ')
  const [text, setText] = useState(''), [asking, setAsking] = useState<'refuse' | 'review' | null>(null), [looks, setLooks] = useState(false)
  const act = useDo(KEY, (v: { path: string; body?: object }) => adminApi.post(`${S}/${s.id}/${v.path}`, v.body ?? {}), () => { setAsking(null); setText('') })
  // The tab is opened first, inside the click, or the browser stops it.
  const enter = useDo(KEY, async () => { const tab = window.open('', '_blank'); try { const { url } = unwrap<{ url: string }>(await adminApi.post(`${S}/${s.id}/link`)); if (tab) { tab.opener = null; tab.location.replace(url) } else window.location.assign(url) } catch (e) { tab?.close(); throw e } })
  const dueForReview = s.kind === 'EMERGENCY' && !!s.approvedEmail && !s.open && !s.reviewedAt
  return (
    <div style={card}>
      <strong>{s.tenantName}</strong> <span style={muted}>{s.tenantSlug}</span>
      {s.kind === 'EMERGENCY' && <Tag color="#FC8181">Emergency</Tag>}{s.open && <Tag color="#F6AD55">Open</Tag>}{s.state === 'ASKED' && <Tag color="#F6AD55">Waits for a second person</Tag>}{s.state === 'REFUSED' && <Tag>Refused</Tag>}{dueForReview && <Tag color="#FC8181">Review by {s.reviewDue}</Tag>}
      <div style={muted}>{s.staffEmail}{s.approvedEmail && `, agreed by ${s.approvedEmail}`}{s.ticket && ` · ${s.ticket}`} · {when(s.startedAt ?? s.askedAt)} · {s.minutes} minutes{s.open && ` until ${when(s.expiresAt)}`}{s.endedBy && ` · ended by ${s.endedBy}`}</div>
      <div>{s.reason}</div>
      <div style={muted}>Parts: {s.modules.map(nameOf).join(', ') || 'not written down'}{s.shows.length > 0 && ` · may also see ${s.shows.map(x => SHOWS.find(k => k[0] === x)?.[1].toLowerCase()).join(', ')}`} · {s.toldAt ? `${s.toldTo} owner(s) told ${when(s.toldAt)}` : s.tellProblem ?? 'owners not told yet'}</div>
      {s.refusedReason && <div>Refused: {s.refusedReason}</div>}
      {s.reviewNotes && <div>Review by {s.reviewedEmail}, {when(s.reviewedAt)}: {s.reviewNotes}</div>}
      <Row>
        {s.open && mine && <Btn disabled={enter.isPending} onClick={() => enter.mutate()}>Open the company</Btn>}
        {s.open && <Btn tone="quiet" disabled={act.isPending} onClick={() => act.mutate({ path: 'end' })}>End</Btn>}
        {s.state === 'ASKED' && approves && !mine && <><Btn disabled={act.isPending} onClick={() => act.mutate({ path: 'approve' })}>Agree</Btn><Btn tone="quiet" onClick={() => setAsking('refuse')}>Refuse</Btn></>}
        {dueForReview && approves && !mine && <Btn onClick={() => setAsking('review')}>Write the review</Btn>}
        {reads && <Btn tone="quiet" aria-expanded={looks} onClick={() => setLooks(!looks)}>{looks ? 'Hide what was opened' : 'What was opened'}</Btn>}
      </Row>
      {s.state === 'ASKED' && mine && <div style={{ ...muted, marginTop: 8 }}>Someone else must agree to your own request.</div>}
      {asking && <div style={{ marginTop: 12 }}>
        <Area label={asking === 'refuse' ? 'Why not' : 'What was looked at, whether it was needed, and what should change'} value={text} onChange={setText} />
        <Row><Btn disabled={act.isPending || !text.trim()} onClick={() => act.mutate({ path: asking, body: { text } })}>Save</Btn><Btn tone="quiet" onClick={() => setAsking(null)}>Cancel</Btn></Row>
      </div>}
      {looks && <Looks id={s.id} />}
      <Wrong error={act.error ?? enter.error} />
    </div>
  )
}

function Looks({ id }: { id: string }) {
  const q = useQuery({ queryKey: [KEY, id], queryFn: async () => unwrap<{ looks: Look[] }>(await adminApi.get(`${S}/${id}`)).looks })
  if (q.isError) return <Wrong error={q.error} />
  if (!q.data) return <p style={muted}>Loading…</p>
  return q.data.length === 0 ? <p style={muted}>Nothing was opened.</p> : <Facts head={['Address', 'Times', 'Last', 'Result']} rows={q.data.map(l => [l.path, l.times, when(l.last), l.refused ?? 'Shown'])} />
}
