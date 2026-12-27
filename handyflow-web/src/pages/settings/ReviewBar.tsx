// src/pages/settings/ReviewBar.tsx — appears after a change: how many, Review, Discard, Save. Review shows before and after, takes the reason and a day to start.
import { useState } from 'react'
import { Dialog } from '../../components/ui/Dialog'
import { TextAreaField, TextField } from '../../components/ui/fields'
import { useKeepUnsaved } from '../../components/ui/useKeepUnsaved'
import { after, inWords } from './registry.logic'
import type { SettingChanges } from './useSettingChanges'

const tomorrow = () => { const d = new Date(); d.setDate(d.getDate() + 1); return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}` }

/** @param onWrong shows the setting that is not right */
export function ReviewBar({ changes, where, onWrong }: { changes: SettingChanges; where: string; onWrong: (key: string) => void }) {
  const [open, setOpen] = useState(false), [reason, setReason] = useState(''), [later, setLater] = useState(false), [day, setDay] = useState(''), [asked, setAsked] = useState(false)
  const n = changes.list.length, words = `${n} ${n === 1 ? 'change' : 'changes'}`
  useKeepUnsaved(n > 0 && !changes.saving)
  if (n === 0) return null
  const missing = changes.needReason && reason.trim().length < 5 ? 'Say why, in a few words.' : null, noDay = later && !day ? 'Choose the day.' : null
  const save = async () => {
    if (missing || noDay) { setAsked(true); setOpen(true); return }
    const done = await changes.save(reason, later ? day : null)
    if (done === true) { setOpen(false); setReason(''); setLater(false); setDay(''); setAsked(false) }
    else if (typeof done === 'string') { setOpen(false); onWrong(done) }
  }
  const failure = changes.failure && <div role="alert" className="hf-say bad">{changes.failure}</div>
  return (
    <>
      <div className="hf-review-bar" role="region" aria-label="Changes that are not saved">
        {!open && failure}
        <div><strong role="status">{words}{where ? ` for ${where}` : ''}</strong>
          <button type="button" className="hf-btn secondary" disabled={changes.saving} onClick={() => setOpen(true)}>Review</button>
          <button type="button" className="hf-btn secondary" disabled={changes.saving} onClick={changes.discard}>Discard</button>
          <button type="button" className="hf-btn primary" disabled={changes.saving} onClick={() => void save()}>{changes.saving ? 'Saving…' : 'Save'}</button></div>
      </div>
      {open && (
        <Dialog title={`Review ${words}`} onClose={() => setOpen(false)} busy={changes.saving} wide actions={<>
          <button type="button" className="hf-btn secondary" disabled={changes.saving} onClick={() => setOpen(false)}>Back</button>
          <button type="button" className="hf-btn primary" disabled={changes.saving} onClick={() => void save()}>{changes.saving ? 'Saving…' : `Save ${words}`}</button></>}>
          <div className="hf-review">
            {failure}
            {where && <p>For {where} and everything under it that has no value of its own.</p>}
            <ul>{changes.list.map(({ setting: s, value: v, draft }) => <li key={s.key}><strong>{s.label}</strong><span><del>{inWords(s, v.value)}</del> <span aria-hidden="true">→</span> <ins>{inWords(s, after(s, v, draft))}</ins></span></li>)}</ul>
            <TextAreaField label={changes.needReason ? 'Reason' : 'Reason (optional)'} hint="Kept in the history." rows={2} value={reason} onChange={setReason} problem={asked ? missing : null} />
            <fieldset><legend>When</legend>
              <label className="hf-tick"><input type="radio" name="when" checked={!later} onChange={() => setLater(false)} /><span>Now</span></label>
              <label className="hf-tick"><input type="radio" name="when" checked={later} onChange={() => setLater(true)} /><span>From a day on</span></label></fieldset>
            {later && <TextField label="First day" type="date" min={tomorrow()} value={day} onChange={setDay} problem={asked ? noDay : null} hint="It starts at midnight. You can cancel it until then." />}
          </div>
        </Dialog>
      )}
    </>
  )
}
