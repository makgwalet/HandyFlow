// src/pages/privacy/PrivacyPage.tsx — what a company may see and decide about its own data: who of HandyFlow looked at it, a copy of everything, AI, security notices, and closing.
import { useState, type ReactNode } from 'react'
import { useInfiniteQuery, useMutation, useQuery, useQueryClient, type UseQueryResult } from '@tanstack/react-query'
import Chip from '../../components/ui/Chip'
import { ConfirmDialog } from '../../components/ui/ConfirmDialog'
import { FactTable } from '../../components/ui/FactTable'
import { PageHeader } from '../../components/ui/PageHeader'
import { SelectField, TextAreaField, TextField, TickField } from '../../components/ui/fields'
import { usePermission } from '../../hooks/usePermission'
import { errorMessage } from '../../store/toast.store'
import { Failure, Loaded } from '../billing/parts'
import { hiddenWords } from '../support-view/supportView.logic'
import { KEY, privacyApi, type Closure, type Export, type Feature, type Kind, type Visit } from './privacy.api'
import { day, did, HOURS, KINDS, part, size, when } from './privacy.logic'
import './privacy.css'

/** One thing done on this page. Whatever it was, the page asks the server again. */
function useDo<V = void>(work: (v: V) => Promise<unknown>, then?: () => void) {
  const qc = useQueryClient()
  return useMutation({ mutationFn: work, onSuccess: () => { void qc.invalidateQueries({ queryKey: [KEY] }); then?.() } })
}

/** The same question with its answer in another shape: a list of all pages, for one. */
const like = <T,>(q: Pick<UseQueryResult<unknown>, 'isError' | 'error' | 'isFetching'> & { refetch: () => unknown }, data: T | undefined) =>
  ({ data, isError: q.isError, error: q.error, isFetching: q.isFetching, refetch: q.refetch }) as unknown as Pick<UseQueryResult<T>, 'data' | 'isError' | 'error' | 'refetch' | 'isFetching'>

export function PrivacyPage() {
  const manages = usePermission('PRIVACY_MANAGE'), audits = usePermission('AUDIT_READ')
  if (!manages && !audits) return <><PageHeader title="Privacy and data" /><p>Only the owners of your company can open this page.</p></>
  return (
    <>
      <PageHeader title="Privacy and data" subtitle="Who looked at your data, a copy of all of it, and what leaves HandyFlow." />
      <div className="hf-privacy">
        <Notices />
        <Access manages={manages} />
        {manages && <Copy />}
        <Ai manages={manages} />
        {manages && <Closing />}
      </div>
    </>
  )
}

const Part = ({ title, help, children }: { title: string; help: ReactNode; children: ReactNode }) => <section aria-label={title}><h2>{title}</h2><p className="help">{help}</p>{children}</section>

// ── Security notices ─────────────────────────────────────────────────────────────────────────────────────────────────

function Notices() {
  const q = useQuery({ queryKey: [KEY, 'notices'], queryFn: privacyApi.notices })
  if (!q.data || q.data.length === 0) return null
  return <Part title="Security notices" help="Incidents that affected your data. Your company decides whether the Information Regulator and the people concerned must hear of it; HandyFlow helps with the facts.">
    <ul className="rows">{q.data.map(n => <li key={n.number}><div><strong>{n.title}</strong><span className="sub">{when(n.toldAt)}</span>{n.message}</div></li>)}</ul>
  </Part>
}

// ── HandyFlow staff ──────────────────────────────────────────────────────────────────────────────────────────────────

function Access({ manages }: { manages: boolean }) {
  const q = useInfiniteQuery({ queryKey: [KEY, 'visits'], initialPageParam: undefined as string | undefined, queryFn: ({ pageParam }) => privacyApi.visits(pageParam), getNextPageParam: last => last.length < 50 ? undefined : last[last.length - 1].from, refetchInterval: 60_000 })
  const all = q.data?.pages.flat()
  return (
    <Part title="Who of HandyFlow looked at your data" help="Our support staff can open your company only with a ticket, for at most 60 minutes and only for the parts they name. They can look and not change anything, and you get an email each time. In an emergency two of our staff must agree first; you hear of it within one working day.">
      <Hidden manages={manages} />
      <h3>Every session</h3>
      <Loaded query={like(q, all)} what="the sessions">{list => list.length === 0 ? <p className="help">Nobody of HandyFlow has opened your company.</p>
        : <ul className="rows">{list.map(v => <Session key={v.id} v={v} manages={manages} />)}</ul>}</Loaded>
      {q.hasNextPage && <button type="button" className="hf-btn secondary more" disabled={q.isFetchingNextPage} onClick={() => void q.fetchNextPage()}>{q.isFetchingNextPage ? 'One moment…' : 'Show older sessions'}</button>}
    </Part>
  )
}

function Session({ v, manages }: { v: Visit; manages: boolean }) {
  const end = useDo(() => privacyApi.end(v.id))
  return (
    <li>
      <div>
        <strong>{when(v.from)}</strong> {v.emergency && <Chip tone="bad">Emergency</Chip>} {v.open && <Chip tone="warn">Open now</Chip>}
        <span className="sub">{v.staff}{v.approvedBy && `, agreed by ${v.approvedBy}`}{v.ticket && `. Ticket ${v.ticket}`}{v.ended ? `. Ended ${when(v.ended)}` : v.until && `. Until ${when(v.until)}`}</span>
        {v.reason}
        <span className="sub">{v.modules.length > 0 && `Parts: ${v.modules.map(part).join(', ')}. `}{v.shows.length > 0 && `Could also see ${hiddenWords(v.shows)}. `}{did(v)}.</span>
        {v.looks.length > 0 && <details><summary>What was opened</summary>
          <FactTable caption="Addresses opened in this session" showCaption={false} columns={[{ title: 'Address' }, { title: 'Times', number: true }, { title: 'Last' }, { title: 'Result' }]}
            rows={v.looks.map(l => ({ key: l.path, cells: [l.path, l.times, when(l.last), l.refused ? 'Refused' : 'Shown'] }))} />
        </details>}
        <Failure error={end.error} />
      </div>
      {v.open && manages && <button type="button" className="hf-btn danger" disabled={end.isPending} onClick={() => end.mutate()}>End this session</button>}
    </li>
  )
}

function Hidden({ manages }: { manages: boolean }) {
  const q = useQuery({ queryKey: [KEY, 'allowed'], queryFn: privacyApi.allowed })
  const [kind, setKind] = useState<Kind | null>(null), [hours, setHours] = useState('4')
  const allow = useDo(() => privacyApi.allow(kind!, Number(hours)), () => setKind(null)), hide = useDo((k: Kind) => privacyApi.hide(k))
  return (
    <>
      <h3>What stays hidden from support</h3>
      <Loaded query={q} what="this">{list => <ul className="rows">{KINDS.map(k => {
        const now = list.find(a => a.shows === k.kind && a.open)
        return <li key={k.kind}>
          <div><strong>{k.title}</strong> <Chip tone={now ? 'warn' : 'ok'}>{now ? 'Support may see this' : 'Hidden'}</Chip><span className="sub">{now ? `Until ${when(now.until)}, allowed by ${now.by ?? 'an owner'}` : k.what}</span></div>
          {manages && (now ? <button type="button" className="hf-btn secondary" disabled={hide.isPending} onClick={() => hide.mutate(k.kind)}>Hide {k.title.toLowerCase()} again</button>
            : <button type="button" className="hf-btn secondary" onClick={() => setKind(k.kind)}>Allow for a while</button>)}
        </li>
      })}</ul>}</Loaded>
      <Failure error={hide.error} />
      {kind && <ConfirmDialog title={`Let support see: ${KINDS.find(k => k.kind === kind)!.title.toLowerCase()}`} yes="Allow it" busy={allow.isPending} error={allow.error} onYes={() => allow.mutate()} onNo={() => { setKind(null); allow.reset() }}>
        <p>Only in a session with a ticket, and only for looking. You can hide it again at any moment.</p>
        <SelectField label="For how long" value={hours} options={HOURS} onChange={setHours} />
      </ConfirmDialog>}
    </>
  )
}

// ── A copy of everything ─────────────────────────────────────────────────────────────────────────────────────────────

const BASE = import.meta.env.VITE_API_URL || 'http://localhost:8080'
const STATE: Record<Export['state'], [string, 'ok' | 'info' | 'bad' | 'neutral']> = { WAITING: ['Waiting to start', 'info'], RUNNING: ['Being made', 'info'], READY: ['Ready', 'ok'], FAILED: ['Did not work', 'bad'], EXPIRED: ['Removed after 7 days', 'neutral'] }

function Copy() {
  const working = (l: Export[] | undefined) => l?.some(e => e.state === 'WAITING' || e.state === 'RUNNING') ?? false
  const q = useQuery({ queryKey: [KEY, 'exports'], queryFn: privacyApi.exports, refetchInterval: q => working(q.state.data) ? 15_000 : false })
  const [asking, setAsking] = useState(false)
  const start = useDo(() => privacyApi.askExport(), () => setAsking(false))
  const load = useMutation({ mutationFn: privacyApi.link, onSuccess: path => window.location.assign(BASE + path) })
  return (
    <Part title="A copy of all your data" help="Every record of every application as CSV and JSON, and all your files, in one ZIP. A list in the file says what is not in it and why. We make it in the background and email the owners when it is ready.">
      <Loaded query={q} what="your exports">{list => <>
        {list.length > 0 && <ul className="rows">{list.map(e => <li key={e.id}>
          <div><strong>{when(e.askedAt)}</strong> <Chip tone={STATE[e.state][1]}>{STATE[e.state][0]}</Chip>
            <span className="sub">Asked by {e.askedBy ?? 'an owner'}{e.state === 'READY' && e.size != null && `. ${e.records?.toLocaleString('en-ZA')} records, ${e.files?.toLocaleString('en-ZA')} files, ${size(e.size)}. Until ${when(e.expiresAt!)}`}{e.problem && `. ${e.problem}`}</span></div>
          {e.state === 'READY' && <button type="button" className="hf-btn primary" disabled={load.isPending} onClick={() => load.mutate(e.id)}>Download</button>}
        </li>)}</ul>}
        <Failure error={load.error} />
        <button type="button" className="hf-btn secondary more" disabled={working(list)} onClick={() => setAsking(true)}>{working(list) ? 'An export is being made' : 'Make a new copy'}</button>
      </>}</Loaded>
      {asking && <ConfirmDialog title="Make a copy of all your data?" yes="Make the copy" busy={start.isPending} error={start.error} onYes={() => start.mutate()} onNo={() => { setAsking(false); start.reset() }}>
        <p>The file holds everything, also pay, identity numbers and health records. Every owner gets an email that you asked for it. You can download it for seven days.</p>
      </ConfirmDialog>}
    </Part>
  )
}

// ── AI ───────────────────────────────────────────────────────────────────────────────────────────────────────────────

function Ai({ manages }: { manages: boolean }) {
  const q = useQuery({ queryKey: [KEY, 'ai'], queryFn: privacyApi.ai })
  const [asked, setAsked] = useState<Feature | null>(null), [sure, setSure] = useState(false), [tried, setTried] = useState(false), [log, setLog] = useState(false)
  const turn = useDo((v: { key: string; on: boolean }) => privacyApi.turn(v.key, v.on), () => setAsked(null))
  return (
    <Part title="AI" help="Every AI feature is off until you switch it on. Before a question leaves HandyFlow we take out names, identity numbers, phone numbers and email addresses. What AI writes is a draft for a person to check.">
      <Loaded query={q} what="the AI features">{list => <ul className="rows">{list.map(f => <li key={f.about.key}>
        <div><strong>{f.about.name}</strong> <Chip tone={f.on ? 'info' : 'neutral'}>{f.on ? 'On' : 'Off'}</Chip>
          <span className="sub">{f.about.purpose}</span><span className="sub">Sent: {f.about.sends}</span><span className="sub">To: {f.about.provider}, {f.about.country}</span>
          <span className="sub">{f.changedAt && `Switched ${f.on ? 'on' : 'off'} ${day(f.changedAt)}${f.changedBy ? ` by ${f.changedBy}` : ''}. `}Asked {f.asked30Days} {f.asked30Days === 1 ? 'time' : 'times'} in 30 days.</span></div>
        {manages && <button type="button" className="hf-btn secondary" aria-label={`Switch ${f.on ? 'off' : 'on'} ${f.about.name}`} disabled={turn.isPending} onClick={() => { if (f.on) turn.mutate({ key: f.about.key, on: false }); else { setSure(false); setTried(false); setAsked(f) } }}>{f.on ? 'Switch off' : 'Switch on'}</button>}
      </li>)}</ul>}</Loaded>
      {!asked && <Failure error={turn.error} />}
      {log ? <Calls /> : <button type="button" className="hf-btn secondary more" onClick={() => setLog(true)}>Show what was asked</button>}
      {asked && <ConfirmDialog title={`Switch on ${asked.about.name}?`} yes="Switch on" busy={turn.isPending} error={turn.error} onNo={() => { setAsked(null); turn.reset() }} onYes={() => { setTried(true); if (sure) turn.mutate({ key: asked.about.key, on: true }) }}>
        <FactTable caption="What you agree to" showCaption={false} columns={[{ title: 'Question', quiet: true }, { title: 'Answer', quiet: true }]} rows={[
          { key: 'p', cells: ['For', asked.about.purpose] }, { key: 's', cells: ['Sent', asked.about.sends] }, { key: 'w', cells: ['To', asked.about.provider] }, { key: 'c', cells: ['Country', asked.about.country] }]} />
        <TickField label="The people concerned know of this where the law asks for it, and I may decide it for our company." checked={sure} onChange={setSure} problem={tried && !sure ? 'Tick this to go on.' : null} />
      </ConfirmDialog>}
    </Part>
  )
}

const OUTCOME = { ANSWERED: 'Answered', FAILED: 'No answer', REFUSED: 'Refused: switched off' }
function Calls() {
  const q = useInfiniteQuery({ queryKey: [KEY, 'calls'], initialPageParam: undefined as string | undefined, queryFn: ({ pageParam }) => privacyApi.calls(pageParam), getNextPageParam: p => p.nextCursor ?? undefined })
  const rows = q.data?.pages.flatMap(p => p.items)
  return (
    <>
      <h3>What was asked</h3>
      <Loaded query={like(q, rows)} what="the list">{list => list.length === 0 ? <p className="help">AI has not been asked anything.</p>
        : <FactTable caption="Questions to AI. The words of a question or an answer are never kept here." columns={[{ title: 'When' }, { title: 'Who' }, { title: 'About' }, { title: 'Model' }, { title: 'Taken out', number: true }, { title: 'Result' }]}
          rows={list.map(c => ({ key: c.id, cells: [when(c.at), c.person ?? '', `${(c.recordType ?? '').toLowerCase().replace(/_/g, ' ')} ${c.recordId?.slice(0, 8) ?? ''}`, c.model, c.removed, OUTCOME[c.outcome]] }))} />}</Loaded>
      {q.hasNextPage && <button type="button" className="hf-btn secondary more" disabled={q.isFetchingNextPage} onClick={() => void q.fetchNextPage()}>Show older ones</button>}
    </>
  )
}

// ── Closing the company ──────────────────────────────────────────────────────────────────────────────────────────────

function Closing() {
  const q = useQuery({ queryKey: [KEY, 'closure'], queryFn: privacyApi.closure })
  const [step, setStep] = useState<'ask' | 'confirm' | null>(null)
  const stop = useDo(() => privacyApi.stopClosure())
  // "No request" is an answer too, and Loaded takes nothing for not loaded yet.
  const query = like(q, q.isSuccess ? { now: q.data ?? null } : undefined)
  return (
    <Part title="Close your company" help="An owner asks, a second person confirms, and 30 days later nobody can sign in any more. Until then everything works as before, invoices for your subscription go on, and any owner can stop it. Closing deletes no records: the law asks for some of them for years, and the rest is removed later by a fixed schedule.">
      <Loaded query={query} what="this">{({ now }) => {
        const open = now?.state === 'ASKED' || now?.state === 'WAITING'
        return <>
          {now && <Where c={now} />}
          <div className="hf-line-actions" style={{ display: 'flex', flexWrap: 'wrap', gap: 8, marginTop: 14 }}>
            {!open && <button type="button" className="hf-btn danger" onClick={() => setStep('ask')}>Close our company</button>}
            {open && <button type="button" className="hf-btn primary" disabled={stop.isPending} onClick={() => stop.mutate()}>Keep our company open</button>}
            {now?.state === 'ASKED' && now.youMayConfirm && <button type="button" className="hf-btn danger" onClick={() => setStep('confirm')}>Confirm the closing</button>}
          </div>
          <Failure error={stop.error} />
        </>
      }}</Loaded>
      {step && <CloseDialog step={step} onClose={() => setStep(null)} />}
    </Part>
  )
}

function Where({ c }: { c: Closure }) {
  if (c.state === 'ASKED') return <p role="status" className="hf-say warn">{c.askedBy ?? 'An owner'} asked for this on {day(c.askedAt)}. {c.youMayConfirm ? 'It waits for your confirmation.' : 'Someone else must confirm it.'} Nothing happens until then.</p>
  if (c.state === 'WAITING') return <p role="status" className="hf-say bad">Your company closes on <strong>{day(c.closesAt!)}</strong>. Download a copy of your data before that day.</p>
  return c.state === 'CANCELLED' ? <p className="help">{c.cancelledBy ?? 'An owner'} stopped the last request on {day(c.cancelledAt!)}.</p> : <p className="help">This company is closed.</p>
}

function CloseDialog({ step, onClose }: { step: 'ask' | 'confirm'; onClose: () => void }) {
  const [name, setName] = useState(''), [reason, setReason] = useState('')
  const go = useDo(() => step === 'ask' ? privacyApi.askClosure(name.trim(), reason) : privacyApi.confirmClosure(name.trim()), onClose)
  return (
    <ConfirmDialog danger title={step === 'ask' ? 'Close our company?' : 'Confirm the closing?'} yes={step === 'ask' ? 'Ask to close it' : 'Close it in 30 days'} no="Go back" busy={go.isPending} onNo={onClose} onYes={() => go.mutate()}
      error={go.error ? errorMessage(go.error) : null}>
      <p>{step === 'ask' ? 'A second person must confirm this. All owners get an email.' : 'The 30 days begin now. All owners get an email with the day.'}</p>
      <TextField label="Type the name of your company" value={name} onChange={setName} autoComplete="off" />
      {step === 'ask' && <TextAreaField label="Why, if you want to tell us" value={reason} onChange={setReason} maxLength={500} />}
    </ConfirmDialog>
  )
}
