// src/pages/privacy/AdminBreachesPage.tsx — the breach register. The steps and their order are the written procedure: docs/platform/BREACH_PROCEDURE.md.
import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { adminApi } from '../../api/client'
import { Area, Btn, Choice, Facts, Head, Row, Tag, Text, Ticks, Wrong } from '../../components/kit'
import { card, muted, unwrap, useDo, when } from '../../components/kit.shared'
import { authStore } from '../../store/auth'

interface Step { step: string; doneAt: string; note: string; reference: string | null; notNeeded: boolean; by: string }
interface Company { id: string; name: string; slug: string; message: string | null; toldAt: string | null; toldBy: string | null; toldTo: number }
interface Breach { id: string; number: number; title: string; whatHappened: string; foundAt: string; severity: string; dataKinds: string[]; people: number | null; ourRole: string; officerEmail: string; state: 'OPEN' | 'CLOSED'; closedAt: string | null; steps: Step[]; companies: Company[]; next: string | null }
const KEY = 'breaches', P = '/privacy/breaches'
const STEPS: Record<string, string> = { CONTAINED: 'Contained', ASSESSED: 'Assessed', CUSTOMERS_TOLD: 'Customers told', REGULATOR_TOLD: 'Information Regulator told', PEOPLE_TOLD: 'People concerned told', LEARNED: 'What we changed' }
const KINDS: [string, string][] = [['CONTACT', 'Contact details'], ['IDENTITY', 'Identity numbers'], ['FINANCIAL', 'Money'], ['PAYROLL', 'Pay'], ['HEALTH', 'Health'], ['CHILDREN', 'Children'], ['SIGN_IN', 'Sign-in details'], ['OTHER', 'Other']]
const here = () => { const d = new Date(); return new Date(d.getTime() - d.getTimezoneOffset() * 60_000).toISOString().slice(0, 16) }

export function AdminBreachesPage() {
  const manages = authStore.can('ADMIN_BREACH_MANAGE'), [adding, setAdding] = useState(false)
  const q = useQuery({ queryKey: [KEY], queryFn: async () => unwrap<Breach[]>(await adminApi.get(P)) })
  return (
    <div>
      <Head title="Breach register">Every time somebody saw or could have seen personal information they should not. For a customer's data HandyFlow is the operator: we tell the customer at once, and the customer decides about the Regulator and the people. For our own data we report on the Regulator's eServices portal ourselves.</Head>
      {manages && (adding ? <Add onClose={() => setAdding(false)} /> : <Row><Btn onClick={() => setAdding(true)}>Add a breach</Btn></Row>)}
      {q.isError && <div style={{ ...card, marginTop: 14 }}><Wrong error={q.error} /></div>}
      <div style={{ marginTop: 14 }}>{q.data?.length === 0 && <div style={card}>The register is empty.</div>}{q.data?.map(b => <One key={b.id} b={b} manages={manages} />)}</div>
    </div>
  )
}

function Add({ onClose }: { onClose: () => void }) {
  const [v, setV] = useState({ title: '', whatHappened: '', foundAt: here(), severity: 'MEDIUM', ourRole: 'OPERATOR', people: '', officerEmail: authStore.get()?.email ?? '' }), [kinds, setKinds] = useState<string[]>([])
  const set = (k: keyof typeof v) => (x: string) => setV(o => ({ ...o, [k]: x }))
  const go = useDo(KEY, () => adminApi.post(P, { ...v, foundAt: new Date(v.foundAt).toISOString(), people: v.people === '' ? null : Number(v.people), dataKinds: kinds }), onClose)
  return (
    <form style={{ ...card, marginTop: 14 }} onSubmit={e => { e.preventDefault(); go.mutate() }}>
      <Text label="Short title" value={v.title} onChange={set('title')} required maxLength={200} />
      <Area label="What happened. Write no names of customers' people here" value={v.whatHappened} onChange={set('whatHappened')} rows={5} />
      <Text label="Found on" type="datetime-local" value={v.foundAt} onChange={set('foundAt')} required />
      <Choice label="How serious" value={v.severity} onChange={set('severity')} options={[['LOW', 'Low'], ['MEDIUM', 'Medium'], ['HIGH', 'High']]} />
      <Choice label="Whose data" value={v.ourRole} onChange={set('ourRole')} options={[['OPERATOR', "A customer's"], ['RESPONSIBLE', "HandyFlow's own"], ['BOTH', 'Both']]} />
      <Ticks label="Kinds of data" chosen={kinds} onChange={setKinds} options={KINDS} />
      <Text label="How many people, as far as known" type="number" min={0} value={v.people} onChange={set('people')} />
      <Text label="Officer in charge (email)" type="email" value={v.officerEmail} onChange={set('officerEmail')} required />
      <Row><Btn type="submit" disabled={go.isPending}>Add to the register</Btn><Btn tone="quiet" onClick={onClose}>Cancel</Btn></Row>
      <Wrong error={go.error} />
    </form>
  )
}

function One({ b, manages }: { b: Breach; manages: boolean }) {
  const [step, setStep] = useState(b.next ?? 'CONTAINED'), [note, setNote] = useState(''), [reference, setReference] = useState(''), [notNeeded, setNotNeeded] = useState(false), [slug, setSlug] = useState(''), [message, setMessage] = useState('')
  const act = useDo(KEY, (v: { path: string; body?: object }) => adminApi.post(`${P}/${b.id}/${v.path}`, v.body ?? {}), () => { setNote(''); setReference(''); setNotNeeded(false); setSlug('') })
  const open = b.state === 'OPEN' && manages
  return (
    <div style={card}>
      <strong>{b.number}. {b.title}</strong><Tag color={b.severity === 'HIGH' ? '#FC8181' : '#F6AD55'}>{b.severity.toLowerCase()}</Tag>{b.state === 'CLOSED' ? <Tag color="#68D391">Closed {when(b.closedAt)}</Tag> : b.next && <Tag color="#FC8181">Next: {STEPS[b.next]}</Tag>}
      <div style={muted}>Found {when(b.foundAt)} · in charge {b.officerEmail} · {b.people == null ? 'number of people not known yet' : b.people === 1 ? '1 person' : `${b.people} people`} · {b.dataKinds.map(k => KINDS.find(x => x[0] === k)?.[1].toLowerCase()).join(', ')}</div>
      <p style={{ whiteSpace: 'pre-wrap' }}>{b.whatHappened}</p>
      {b.steps.length > 0 && <Facts head={['Step', 'When', 'What', 'By']} rows={b.steps.map(s => [STEPS[s.step], when(s.doneAt), `${s.notNeeded ? 'Not needed: ' : ''}${s.note}${s.reference ? ` (reference ${s.reference})` : ''}`, s.by])} />}
      {b.companies.length > 0 && <Facts head={['Customer', 'Told', '']} rows={b.companies.map(c => [c.name, c.toldAt ? `${when(c.toldAt)} by ${c.toldBy}, ${c.toldTo} owner(s)` : 'Not yet', open && !c.toldAt ? <Btn key="t" disabled={act.isPending || !message.trim()} onClick={() => act.mutate({ path: `companies/${c.id}/tell`, body: { message } })}>Send the message below</Btn> : ''])} />}
      {open && <>
        {b.companies.some(c => !c.toldAt) && <div style={{ marginTop: 12 }}><Area label="Message to the customer: what happened, which data, what we did, what they can do" value={message} onChange={setMessage} rows={5} /></div>}
        <details style={{ marginTop: 12 }}><summary>Add an affected customer</summary><div style={{ marginTop: 8 }}><Text label="Short name of the company" value={slug} onChange={setSlug} /><Btn disabled={act.isPending || !slug.trim()} onClick={() => act.mutate({ path: 'companies', body: { slug: slug.trim() } })}>Add</Btn></div></details>
        <details style={{ marginTop: 12 }}><summary>Write down a step</summary><div style={{ marginTop: 8 }}>
          <Choice label="Step" value={step} onChange={setStep} options={Object.entries(STEPS)} />
          <Area label="What was done" value={note} onChange={setNote} />
          {step === 'REGULATOR_TOLD' && !notNeeded && <Text label="Reference from the eServices portal" value={reference} onChange={setReference} />}
          <label style={{ display: 'flex', gap: 6, marginBottom: 12 }}><input type="checkbox" checked={notNeeded} onChange={e => setNotNeeded(e.target.checked)} /> Not needed here, for the reason above</label>
          <Btn disabled={act.isPending || !note.trim()} onClick={() => act.mutate({ path: 'steps', body: { step, note, reference: reference || null, notNeeded } })}>Save the step</Btn>
        </div></details>
        <Row><Btn tone="quiet" disabled={act.isPending || !!b.next} onClick={() => act.mutate({ path: 'close' })}>Close it</Btn></Row>
      </>}
      <Wrong error={act.error} />
    </div>
  )
}
