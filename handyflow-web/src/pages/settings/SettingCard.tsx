// src/pages/settings/SettingCard.tsx — one card of settings: each with its label, help, value, where that comes from, and its history.
import { useState } from 'react'
import { useQueryClient } from '@tanstack/react-query'
import { History } from 'lucide-react'
import { ask } from '../../components/ui/ask'
import { Dialog } from '../../components/ui/Dialog'
import { ErrorState } from '../../components/ui/ErrorState'
import { SelectField, TextAreaField, TextField, TickField } from '../../components/ui/fields'
import { Skeleton } from '../../components/ui/Skeleton'
import { usePermission } from '../../hooks/usePermission'
import { errorMessage, toast } from '../../store/toast.store'
import { COMPANY, settingsApi, useHistory, type Booked, type Card, type Setting, type Value } from './registry.api'
import { fieldId, fromWords, inWords, toInput, type Input } from './registry.logic'
import type { SettingChanges } from './useSettingChanges'

const day = (iso: string) => new Date(iso).toLocaleDateString('en-ZA', { day: 'numeric', month: 'short', year: 'numeric' })
const moment = (iso: string) => new Date(iso).toLocaleString('en-ZA', { day: 'numeric', month: 'short', year: 'numeric', hour: '2-digit', minute: '2-digit' })

export function SettingCard({ card, scope, changes }: { card: Card; scope: string; changes: SettingChanges }) {
  const shown = card.settings.filter(s => changes.value(s.key))
  if (shown.length === 0) return null
  return <section aria-label={card.title}><h2>{card.title}</h2>{card.help && <p className="help">{card.help}</p>}<div className="hf-setting-list">{shown.map(s => <Line key={s.key} s={s} v={changes.value(s.key)!} scope={scope} changes={changes} />)}</div></section>
}

function Line({ s, v, scope, changes }: { s: Setting; v: Value; scope: string; changes: SettingChanges }) {
  const [past, setPast] = useState(false), mayAudit = usePermission('AUDIT_READ')
  const draft = changes.changed(s.key), company = scope === COMPANY
  const canReset = v.own && v.mayChange && !draft && !(company && s.standard == null)
  return (
    <div className={`hf-setting${draft ? ' changed' : ''}`}>
      <Control s={s} v={v} changes={changes} />
      <p className="about">
        {draft ? <span className="new">{'reset' in draft ? `Back to ${fromWords(v.withoutFrom)}: ${inWords(s, v.without)}` : 'restore' in draft ? `Restored: ${inWords(s, draft.restored)}` : 'Changed, not saved'}</span>
          : company ? v.from.place === 'STANDARD' && s.standard != null && <span>Standard</span>
            : v.own ? <span>Set here</span> : <span>Inherited from {fromWords(v.from)}</span>}
        {draft && <button type="button" aria-label={`Undo the change of ${s.label}`} onClick={() => changes.undo(s.key)}>Undo</button>}
        {canReset && <button type="button" aria-label={`${company ? 'Use the standard' : 'Reset'}: ${s.label}`} onClick={() => changes.reset(s)}>{company ? 'Use the standard' : 'Reset'}</button>}
        {(v.mayChange || mayAudit) && <button type="button" aria-label={`History of ${s.label}`} onClick={() => setPast(true)}><History size={13} aria-hidden="true" />History</button>}
      </p>
      {v.booked.map(b => <BookedLine key={b.id} s={s} b={b} may={v.mayChange} />)}
      {past && <PastPanel s={s} scope={scope} onClose={() => setPast(false)} onRestore={(n, was) => { changes.restore(s, n, was); setPast(false) }} />}
    </div>
  )
}

function Control({ s, v, changes }: { s: Setting; v: Value; changes: SettingChanges }) {
  const draft = changes.drafts[s.key]
  const input: Input = draft && 'input' in draft ? draft.input : toInput(s, draft ? 'reset' in draft ? v.without : draft.restored : v.value)
  const id = fieldId(s.key), problem = changes.problems[s.key], disabled = !v.mayChange || changes.saving
  const set = (i: Input) => changes.type(s, i), leave = () => changes.leave(s)
  const hint = s.sensitive && v.value != null ? <>{s.help} Saved now: {String(v.value)}.</> : s.help ?? undefined
  if (s.type === 'YES_NO') return <TickField label={s.label} hint={hint} id={id} problem={problem} disabled={disabled} checked={input === true} onChange={set} />
  if (s.type === 'CHOICES') return (
    <fieldset className="hf-ticks" id={id} tabIndex={-1} aria-describedby={problem ? `${id}p` : undefined}><legend>{s.label}</legend>{hint && <p>{hint}</p>}
      <div>{s.choices.map(c => <label key={c.value} className="hf-tick"><input type="checkbox" disabled={disabled} checked={(input as string[]).includes(c.value)}
        onChange={e => set(e.target.checked ? [...input as string[], c.value] : (input as string[]).filter(x => x !== c.value))} /><span>{c.label}</span></label>)}</div>
      {problem && <span className="problem" id={`${id}p`}>{problem}</span>}
    </fieldset>
  )
  const label = `${s.label}${s.type === 'MONEY' ? ' (R)' : s.unit ? ` (${s.unit})` : ''}`
  const field = { label, hint, id, problem, disabled, value: input as string, onChange: set, onBlur: leave }
  if (s.type === 'CHOICE') return <SelectField {...field} none={s.required ? undefined : 'None'} options={s.choices} />
  if (s.type === 'LONG_TEXT') return <TextAreaField {...field} rows={3} />
  return <TextField {...field} inputMode={s.type === 'WHOLE' ? 'numeric' : ['DECIMAL', 'MONEY', 'PERCENT'].includes(s.type) ? 'decimal' : undefined} type={s.type === 'EMAIL' ? 'email' : s.type === 'PHONE' ? 'tel' : 'text'}
    autoComplete="off" placeholder={s.sensitive ? 'Type a new one to replace it' : v.value == null ? 'Empty' : undefined} />
}

function BookedLine({ s, b, may }: { s: Setting; b: Booked; may: boolean }) {
  const qc = useQueryClient(), [busy, setBusy] = useState(false)
  const cancel = async () => {
    if (!await ask({ title: 'Cancel this change?', text: `${s.label} then stays as it is after ${day(b.startsAt)}.`, yes: 'Cancel the change', no: 'Keep it', danger: true })) return
    setBusy(true)
    try { await settingsApi.cancel(b.id); toast.success('The change was cancelled.') } catch (e) { toast.error(errorMessage(e, 'It was not cancelled.')) }
    setBusy(false); void qc.invalidateQueries({ queryKey: ['settings'] })
  }
  return <p className="about booked"><span>From {day(b.startsAt)}: {b.reset ? 'reset to ' : ''}{inWords(s, b.value)}{b.by ? `, by ${b.by}` : ''}</span>{may && <button type="button" aria-label={`Cancel the change of ${s.label} on ${day(b.startsAt)}`} disabled={busy} onClick={() => void cancel()}>Cancel</button>}</p>
}

const STATE = { BOOKED: 'Has not started', CANCELLED: 'Cancelled', FAILED: 'Could not start' } as const

function PastPanel({ s, scope, onClose, onRestore }: { s: Setting; scope: string; onClose: () => void; onRestore: (version: number, was: Value['value']) => void }) {
  const q = useHistory(s.key, scope)
  return (
    <Dialog title={`History: ${s.label}`} onClose={onClose} side>
      {q.isError ? <ErrorState title="The history could not be loaded" error={q.error} retrying={q.isFetching} onRetry={() => void q.refetch()} />
        : !q.data ? <Skeleton shape="rows" count={3} label="Loading the history" />
          : q.data.length === 0 ? <p>Nobody has changed this {scope === COMPANY ? 'in Settings yet' : 'here yet'}.</p>
            : <ol className="hf-past">{q.data.map((h, i) => (
              <li key={h.id ?? i}>
                <strong>{h.kind === 'RESET' ? `Reset to ${inWords(s, h.after)}` : inWords(s, h.after)}{h.now && <span className="tag">Now</span>}{h.state !== 'LIVE' && <span className="tag">{STATE[h.state]}</span>}</strong>
                {h.kind === 'FOUND' ? <span>{h.id && !h.now && q.data[i + 1] == null ? 'What it was before the first change here' : 'Changed outside Settings, so nobody is written down'}</span>
                  : <span>Before: {inWords(s, h.before)}</span>}
                {h.kind !== 'FOUND' && h.at && <span>{h.by ?? 'Somebody who has left'}, {moment(h.at)}{h.startsAt && h.state !== 'LIVE' ? `, from ${day(h.startsAt)}` : ''}</span>}
                {h.reason && <span>“{h.reason}”</span>}
                {h.note && <span>{h.note}</span>}
                {h.mayRestore && <button type="button" className="hf-btn secondary" aria-label={`Restore ${inWords(s, h.after)}`} onClick={() => onRestore(h.version, h.after)}>Restore</button>}
              </li>))}</ol>}
    </Dialog>
  )
}
