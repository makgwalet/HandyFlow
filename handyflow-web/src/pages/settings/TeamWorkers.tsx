// src/pages/settings/TeamWorkers.tsx — Settings, Team, Field workers: people with an app and a PIN, their phones, and work from phones that somebody has to decide about.
import { useState } from 'react'
import { useQueryClient } from '@tanstack/react-query'
import { Plus, Smartphone } from 'lucide-react'
import Chip, { type ChipTone } from '../../components/ui/Chip'
import { Dialog } from '../../components/ui/Dialog'
import { EmptyState } from '../../components/ui/EmptyState'
import { ErrorState } from '../../components/ui/ErrorState'
import { SelectField, TextField } from '../../components/ui/fields'
import { Fields, Form, FormActions } from '../../components/ui/Form'
import { Lookup, type LookupItem } from '../../components/ui/Lookup'
import { Skeleton } from '../../components/ui/Skeleton'
import { useForm } from '../../components/ui/useForm'
import { usePermission } from '../../hooks/usePermission'
import { toast } from '../../store/toast.store'
import { accessApi, endOf } from './access.api'
import { placesWrong, unpackPlaces } from './orgUnits.api'
import { PlacesField } from './TeamPlaces'
import { dateText } from './team.shared'
import { factsOf, usePhones, useWaiting, useWorkerOptions, useWorkers, useWorkerSettings, workersApi, workName, type Code, type Phone, type Waiting, type Worker } from './workers.api'

const STATUS: Record<Worker['status'], [string, ChipTone]> = { ACTIVE: ['Active', 'ok'], PAUSED: ['Paused', 'warn'], ENDED: ['Left', 'neutral'] }
const moment = (iso: string) => new Date(iso).toLocaleString('en-ZA', { day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' })
const why = (v: { reason: string }) => ({ reason: !v.reason.trim() && 'Say why, in a few words.' })

/** Shown once: the server keeps neither. */
interface Secret { title: string; staffNo?: string; pin?: string | null; code?: Code | null }
type Open = { what: 'add' | 'shared' } | { what: 'secret'; secret: Secret } | { what: 'end' | 'code'; worker: Worker } | { what: 'block'; phone: Phone } | { what: 'settle'; item: Waiting } | null

export function TeamWorkers() {
  const workers = useWorkers(), phones = usePhones(), waiting = useWaiting(), qc = useQueryClient()
  const manage = usePermission('WORKER_MANAGE'), devices = usePermission('DEVICE_MANAGE'), mayEnd = usePermission('USER_DEACTIVATE')
  const [open, setOpen] = useState<Open>(null), close = () => setOpen(null)
  const [old, setOld] = useState(false)
  const refresh = () => void qc.invalidateQueries({ queryKey: ['workers'] })
  const show = (secret: Secret) => { refresh(); setOpen({ what: 'secret', secret }) }

  if (workers.isLoading) return <Skeleton shape="rows" count={4} label="Loading field workers" />
  if (workers.isError) return <ErrorState title="The field workers could not be loaded" error={workers.error} onRetry={() => void workers.refetch()} />
  const people = workers.data ?? [], all = phones.data ?? [], blocked = all.filter(p => p.revokedAt), items = waiting.data ?? []

  const newPin = async (w: Worker) => {
    try { show({ title: `New PIN for ${w.name}`, staffNo: w.staffNo, pin: (await workersApi.resetPin(w.id)).pin }) } catch (e) { toast.error((e as { response?: { data?: { message?: string } } }).response?.data?.message ?? 'The PIN could not be reset.') }
  }

  return (
    <div className="hf-workers">
      <p className="hint">Field workers sign in to one app with a staff number and a PIN, on a phone that you register. They cannot open the web, and they do not use a seat.</p>

      {items.length > 0 && (
        <section aria-labelledby="hf-w-review">
          <h3 id="hf-w-review">Waiting for you ({items.length})</h3>
          <p className="hint">Work that phones sent and that did not fit any more, or came late. Nothing was overwritten.</p>
          <ul className="hf-lines">{items.map(i => (
            <li key={`${i.app}${i.id}`}>
              <span><strong>{workName(i.type)}</strong> by {i.person} <Chip tone={i.state === 'CONFLICT' ? 'warn' : 'info'}>{i.state === 'CONFLICT' ? 'Not saved yet' : 'Saved, please look'}</Chip>
                <span className="sub">{[`Done ${moment(i.capturedAt)}`, `arrived ${moment(i.receivedAt)}`, i.phone].filter(Boolean).join(' · ')}</span>
                <span className="sub">{i.message ?? (i.review === 'AFTER_END' ? 'It was sent after their last day.' : 'It arrived after the time limit.')}</span></span>
              <button type="button" className="hf-btn secondary" aria-label={`Decide about ${workName(i.type)} by ${i.person}`} onClick={() => setOpen({ what: 'settle', item: i })}>Decide</button>
            </li>
          ))}</ul>
        </section>
      )}

      <section aria-labelledby="hf-w-people">
        <h3 id="hf-w-people">People ({people.length})</h3>
        {manage && <div className="hf-line-actions"><button type="button" className="hf-btn primary" onClick={() => setOpen({ what: 'add' })}><Plus size={15} aria-hidden="true" />Add a field worker</button></div>}
        {!people.length ? <EmptyState title="No field workers yet" text="Add a driver from your employees. You get a first PIN and a code for their phone." /> : (
          <ul className="hf-lines">{people.map(w => (
            <li key={w.id}>
              <span><strong>{w.name}</strong> <Chip tone={STATUS[w.status][1]}>{STATUS[w.status][0]}</Chip>{w.pinLockedUntil && <> <Chip tone="bad">PIN locked until {moment(w.pinLockedUntil).split(', ').pop()}</Chip></>}
                <span className="sub">{[`Staff number ${w.staffNo}`, w.phones === 0 && 'no phone of their own', w.pinToChoose && 'has not signed in yet', w.lastDay && `last active ${dateText(w.lastDay)}`, w.endsAt && w.status !== 'ENDED' && `until ${dateText(new Date(new Date(w.endsAt).getTime() - 1).toISOString())}`, w.webToo && 'also signs in on the web'].filter(Boolean).join(' · ')}</span></span>
              {w.status === 'ACTIVE' && devices && w.apps.length > 0 && <button type="button" className="hf-btn secondary" aria-label={`Phone code for ${w.name}`} onClick={() => setOpen({ what: 'code', worker: w })}>Phone code</button>}
              {w.status === 'ACTIVE' && manage && <button type="button" className="hf-btn secondary" aria-label={`New PIN for ${w.name}`} onClick={() => void newPin(w)}>New PIN</button>}
              {w.status === 'ACTIVE' && manage && (w.webToo || mayEnd) && <button type="button" className="hf-btn secondary" aria-label={w.webToo ? `Take the app away from ${w.name}` : `End access of ${w.name}`} onClick={() => setOpen({ what: 'end', worker: w })}>{w.webToo ? 'Take the app away' : 'End access'}</button>}
            </li>
          ))}</ul>
        )}
      </section>

      {devices && (
        <section aria-labelledby="hf-w-phones">
          <h3 id="hf-w-phones">Phones ({all.length - blocked.length})</h3>
          <div className="hf-line-actions">
            <button type="button" className="hf-btn secondary" onClick={() => setOpen({ what: 'shared' })}><Smartphone size={15} aria-hidden="true" />Register a shared phone</button>
            {blocked.length > 0 && <button type="button" className="hf-btn secondary" aria-expanded={old} onClick={() => setOld(o => !o)}>{old ? 'Hide' : 'Show'} blocked phones ({blocked.length})</button>}
          </div>
          {phones.isError ? <ErrorState title="The phones could not be loaded" error={phones.error} onRetry={() => void phones.refetch()} /> : (
            <ul className="hf-lines">{all.filter(p => old || !p.revokedAt).map(p => (
              <li key={p.id}>
                <span><strong>{p.name}</strong> <Chip tone={p.revokedAt ? 'bad' : 'neutral'}>{p.revokedAt ? 'Blocked' : p.shared ? 'Shared' : 'Own phone'}</Chip>
                  <span className="sub">{[p.model, p.revokedAt ? `${p.revokeReason} (${dateText(p.revokedAt)})` : `last seen ${moment(p.lastSeenAt)}`].filter(Boolean).join(' · ')}</span></span>
                {!p.revokedAt && <button type="button" className="hf-btn secondary" aria-label={`Lost or stolen: ${p.name}`} onClick={() => setOpen({ what: 'block', phone: p })}>Lost or stolen</button>}
              </li>
            ))}</ul>
          )}
          <OfflineLimit />
        </section>
      )}

      {open?.what === 'add' && <Add onClose={close} onDone={show} />}
      {open?.what === 'shared' && <Shared onClose={close} onDone={show} />}
      {open?.what === 'code' && <PhoneCode worker={open.worker} onClose={close} onDone={show} />}
      {open?.what === 'secret' && <Shown secret={open.secret} onClose={close} />}
      {open?.what === 'end' && <Why title={open.worker.webToo ? `Take the app away from ${open.worker.name}?` : `End the access of ${open.worker.name}?`} button={open.worker.webToo ? 'Take it away' : 'End access'} onClose={close} onDone={refresh}
        text={open.worker.webToo ? 'Their web sign-in stays. Work that is still on the phone is not accepted any more, so let them send it first.' : 'They cannot sign in any more. Work they did before can still arrive for seven days, and you will be asked to look at it.'}
        send={async reason => { if (open.worker.webToo) for (const a of open.worker.apps) await workersApi.removeApp(open.worker.id, a, reason); else await accessApi.end(open.worker.id, reason, null) }} />}
      {open?.what === 'block' && <Why title={`Block ${open.phone.name}?`} button="Block the phone" onClose={close} onDone={refresh} send={reason => workersApi.block(open.phone.id, reason)}
        text="It is shut out within 15 seconds. The app deletes everything on the phone when it next has signal, also work that was not sent yet. Register another phone with a new code." />}
      {open?.what === 'settle' && <Settle item={open.item} onClose={close} onDone={refresh} />}
    </div>
  )
}

function Add({ onClose, onDone }: { onClose: () => void; onDone: (s: Secret) => void }) {
  const o = useWorkerOptions(), apps = o.data?.apps ?? [], [person, setPerson] = useState<LookupItem | null>(null)
  const form = useForm({
    initial: { employeeId: '', app: apps[0]?.key ?? '', staffNo: '', until: '', limited: false as boolean, places: '' },
    check: v => ({ employeeId: !v.employeeId && 'Choose an employee.', app: !v.app && 'Choose an app.', limited: placesWrong(v) }),
    save: async v => {
      const h = await workersApi.add({ employeeId: v.employeeId, app: v.app, staffNo: v.staffNo.trim() || null, phone: null, unitIds: v.limited ? unpackPlaces(v.places) : [], endsAt: endOf(v.until) })
      onDone({ title: `${person?.name} is ready`, staffNo: h.staffNo, pin: h.pin, code: h.code })
    },
  })
  const search = async (words: string) => {
    const w = words.trim().toLowerCase()
    return { items: (o.data?.employees ?? []).filter(e => !w || `${e.name} ${e.employeeNumber}`.toLowerCase().includes(w)).slice(0, 50).map(e => ({ id: e.employeeId, name: e.name, detail: [e.employeeNumber, e.jobTitle].filter(Boolean).join(', ') })), more: false }
  }
  if (o.isLoading) return <Dialog title="Add a field worker" onClose={onClose}><Skeleton shape="rows" count={3} label="Loading your employees" /></Dialog>
  if (o.isError) return <Dialog title="Add a field worker" onClose={onClose}><ErrorState title="Your employees could not be loaded" error={o.error} onRetry={() => void o.refetch()} /></Dialog>
  return (
    <Dialog wide title="Add a field worker" onClose={onClose} busy={form.saving}>
      <Form form={form}>
        <Fields hint="Only employees in HR can become field workers. Somebody who signs in on the web already keeps that and gets a PIN beside it.">
          <Lookup label="Employee" kind="field-worker-candidates" id={form.field('employeeId').id} problem={form.field('employeeId').problem} value={person} onChange={p => { setPerson(p); form.set('employeeId', p?.id ?? '') }} search={search} common={async () => (await search('')).items.slice(0, 5)} />
          <SelectField label="App" options={apps.map(a => ({ value: a.key, label: a.name }))} {...form.field('app')} />
          <TextField label="Staff number (empty: the one in HR)" maxLength={30} {...form.field('staffNo')} />
          <TextField label="Last day (empty: no end)" type="date" {...form.field('until')} />
        </Fields>
        <PlacesField limit={form.tick('limited')} places={form.values.places} onPlaces={p => { form.set('places', p); form.set('limited', true) }} />
        <FormActions form={form} always save="Add" onCancel={onClose} />
      </Form>
    </Dialog>
  )
}

function Shared({ onClose, onDone }: { onClose: () => void; onDone: (s: Secret) => void }) {
  const o = useWorkerOptions(), workers = useWorkers(), keys = o.data?.apps ?? [...new Set((workers.data ?? []).flatMap(w => w.apps))].map(key => ({ key, name: key }))
  const form = useForm({ initial: { name: '', app: keys[0]?.key ?? '' }, check: v => ({ name: !v.name.trim() && 'Give the phone a name, for example Durban depot 1.', app: !v.app && 'Choose an app.' }), save: async v => onDone({ title: `Code for ${v.name.trim()}`, code: await workersApi.sharedCode(v.app, v.name.trim()) }) })
  return (
    <Dialog title="Register a shared phone" onClose={onClose} busy={form.saving}>
      <Form form={form}>
        <Fields hint="Everybody with this app can sign in on it with their own number and PIN. Work keeps the name of the person who did it.">
          <TextField label="Name of the phone" full required maxLength={100} {...form.field('name')} />
          <SelectField label="App" full options={keys.map(a => ({ value: a.key, label: a.name }))} {...form.field('app')} />
        </Fields>
        <FormActions form={form} always save="Make a code" onCancel={onClose} />
      </Form>
    </Dialog>
  )
}

function PhoneCode({ worker, onClose, onDone }: { worker: Worker; onClose: () => void; onDone: (s: Secret) => void }) {
  const form = useForm({ initial: { app: worker.apps[0] }, save: async v => onDone({ title: `Code for a phone of ${worker.name}`, staffNo: worker.staffNo, code: await workersApi.code(worker.id, v.app) }) })
  return (
    <Dialog title={`A phone for ${worker.name}`} onClose={onClose} busy={form.saving}>
      <Form form={form}>
        {worker.apps.length > 1 && <Fields><SelectField label="App" full options={worker.apps} {...form.field('app')} /></Fields>}
        <p>The phone they have now works until the new one is registered. Then it is blocked, so let them send their work first.</p>
        <FormActions form={form} always save="Make a code" onCancel={onClose} />
      </Form>
    </Dialog>
  )
}

function Shown({ secret: s, onClose }: { secret: Secret; onClose: () => void }) {
  return (
    <Dialog title={s.title} onClose={onClose} actions={<button type="button" className="hf-btn primary" onClick={onClose}>Done</button>}>
      <p>This is shown once. Give it to the person yourself, not by email.</p>
      <dl className="hf-secret">
        {s.code && <><dt>Code for the phone</dt><dd><code>{s.code.code}</code><span className="sub">Works once, until {moment(s.code.expiresAt)}</span></dd></>}
        {s.staffNo && <><dt>Staff number</dt><dd><code>{s.staffNo}</code></dd></>}
        {s.pin && <><dt>First PIN</dt><dd><code>{s.pin}</code><span className="sub">They choose their own when they sign in</span></dd></>}
      </dl>
    </Dialog>
  )
}

function Why({ title, text, button, send, onClose, onDone }: { title: string; text: string; button: string; send: (reason: string) => Promise<unknown>; onClose: () => void; onDone: () => void }) {
  const form = useForm({ initial: { reason: '' }, check: why, save: async v => { await send(v.reason.trim()); onDone(); onClose(); toast.success('Done.') } })
  return (
    <Dialog title={title} onClose={onClose} busy={form.saving}>
      <Form form={form}>
        <Fields hint={text}><TextField label="Why" full required {...form.field('reason')} /></Fields>
        <FormActions form={form} always save={button} saving="One moment…" onCancel={onClose} />
      </Form>
    </Dialog>
  )
}

function Settle({ item: i, onClose, onDone }: { item: Waiting; onClose: () => void; onDone: () => void }) {
  const open = i.state === 'CONFLICT', facts = factsOf(i.payload), [still, setStill] = useState('')
  const form = useForm({
    initial: { reason: '', what: open ? '' : 'close' }, check: v => ({ ...why(v), what: !v.what && 'Choose what to do.' }),
    save: async v => {
      setStill('')
      const r = await workersApi.settle(i, v.what === 'again', v.reason.trim())
      onDone()
      if (r?.state === 'CONFLICT') { setStill(r.message ?? 'It was refused again.'); return }
      onClose(); toast.success(v.what === 'again' ? `Saved in the name of ${i.person}.` : 'Closed.')
    },
  })
  return (
    <Dialog wide title={`${workName(i.type)} by ${i.person}`} onClose={onClose} busy={form.saving}>
      <p>Done {moment(i.capturedAt)}, arrived {moment(i.receivedAt)}. {i.message}</p>
      {facts.length > 0 && <dl className="hf-facts">{facts.map(([k, v], n) => <div key={n}><dt>{k}</dt><dd>{v}</dd></div>)}</dl>}
      {still && <div role="alert" className="hf-say bad">Not saved: {still}</div>}
      <Form form={form}>
        <Fields>
          {open && <SelectField label="What to do" full none="Choose" options={[{ value: 'again', label: 'Save it now, as if it had arrived in time' }, { value: 'close', label: 'Do not save it: it was settled in another way' }]} {...form.field('what')} />}
          <TextField label="Why" full required hint={open ? 'The worker sees this when you do not save it.' : undefined} {...form.field('reason')} />
        </Fields>
        <FormActions form={form} always save={open ? 'Confirm' : 'I have looked at it'} saving="One moment…" onCancel={onClose} />
      </Form>
    </Dialog>
  )
}

function OfflineLimit() {
  const q = useWorkerSettings(), qc = useQueryClient(), most = q.data?.most ?? 72
  const form = useForm({
    initial: { hours: String(q.data?.offlineHours ?? '') }, check: v => ({ hours: !(/^\d+$/.test(v.hours) && Number(v.hours) >= 1 && Number(v.hours) <= most) && `Enter 1 to ${most} hours.` }),
    save: async v => { await workersApi.settings(Number(v.hours)); void qc.invalidateQueries({ queryKey: ['workers', 'settings'] }) },
  })
  if (!q.data) return null
  return (
    <Form form={form}>
      <Fields title="Without signal" hint={`After this many hours without contact a phone does not open any more, and work that is older waits for you. At most ${most}.`}>
        <TextField label="Hours without contact" inputMode="numeric" {...form.field('hours')} />
      </Fields>
      <FormActions form={form} save="Save" saved="Saved. Phones hear it when they are next in contact." />
    </Form>
  )
}
