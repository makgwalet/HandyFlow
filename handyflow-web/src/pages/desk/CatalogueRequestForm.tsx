// The questions of one catalogue item plus contact details. Used by staff (on someone's behalf) and by the public portal.
import { useState } from 'react'
import { validateAnswers, cleanAnswers, type CatalogueField } from './desk.logic'

const inp: React.CSSProperties = { width: '100%', padding: '10px 13px', border: '1.5px solid var(--hf-border)', borderRadius: 9, fontSize: 14, boxSizing: 'border-box', background: 'var(--hf-surface)', outline: 'none', fontFamily: 'inherit' }
const lbl: React.CSSProperties = { display: 'block', fontSize: 12, fontWeight: 700, color: 'var(--hf-text-muted)', textTransform: 'uppercase', letterSpacing: '0.06em', marginBottom: 7 }
const primary: React.CSSProperties = { padding: '11px 20px', borderRadius: 9, border: 'none', background: 'var(--hf-primary)', color: 'var(--hf-text-on-solid)', fontWeight: 700, fontSize: 14, cursor: 'pointer' }

export interface RequestBody { requesterName: string; requesterEmail: string | null; requesterPhone: string | null; answers: Record<string, string> }

/** Message for the contact part of the form, or null. Mirrors the server (name needed; a way to reach them). */
export function validateContact(name: string, email: string, phone: string): string | null {
  if (!name.trim()) return 'Please enter the requester\'s name.'
  const e = email.trim()
  if (e && !/^[^@\s<>"]+@[^@\s<>"]+\.[^@\s<>"]+$/.test(e)) return 'Please enter a valid email address.'
  if (!e && !phone.trim()) return 'Please give an email address or phone number.'
  return null
}

export function CatalogueRequestForm({ form, onSubmit, pending, serverError, submitLabel = 'Submit request', nameLabel = 'Your name' }: {
  form: CatalogueField[]; onSubmit: (b: RequestBody) => void; pending: boolean; serverError?: string
  submitLabel?: string; nameLabel?: string
}) {
  const [name, setName] = useState('')
  const [email, setEmail] = useState('')
  const [phone, setPhone] = useState('')
  const [answers, setAnswers] = useState<Record<string, string>>({})
  const [error, setError] = useState('')
  const set = (k: string, v: string) => setAnswers(a => ({ ...a, [k]: v }))

  const submit = (e: React.FormEvent) => {
    e.preventDefault()
    const problem = validateContact(name, email, phone) ?? validateAnswers(form, answers)
    if (problem) { setError(problem); return }
    setError('')
    onSubmit({ requesterName: name.trim(), requesterEmail: email.trim() || null, requesterPhone: phone.trim() || null, answers: cleanAnswers(form, answers) })
  }

  return (
    <form onSubmit={submit} noValidate>
      <div style={{ marginBottom: 14 }}><label style={lbl} htmlFor="cr-name">{nameLabel} *</label>
        <input id="cr-name" style={inp} value={name} maxLength={200} onChange={e => setName(e.target.value)} /></div>
      <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 14, marginBottom: 18 }}>
        <div><label style={lbl} htmlFor="cr-email">Email</label>
          <input id="cr-email" type="email" style={inp} value={email} maxLength={254} onChange={e => setEmail(e.target.value)} /></div>
        <div><label style={lbl} htmlFor="cr-phone">Phone</label>
          <input id="cr-phone" style={inp} value={phone} maxLength={50} onChange={e => setPhone(e.target.value)} /></div>
      </div>
      {form.map(f => {
        const id = `cr-${f.key}`
        const label = `${f.label}${f.required ? ' *' : ''}`
        const v = answers[f.key] ?? ''
        return (
          <div key={f.key} style={{ marginBottom: 14 }}>
            <label style={lbl} htmlFor={id}>{label}</label>
            {f.type === 'TEXTAREA' ? <textarea id={id} style={{ ...inp, minHeight: 90, resize: 'vertical' }} value={v} maxLength={2000} onChange={e => set(f.key, e.target.value)} />
              : f.type === 'SELECT' ? (
                <select id={id} style={inp} value={v} onChange={e => set(f.key, e.target.value)}>
                  <option value="">Choose...</option>
                  {(f.options ?? []).map(o => <option key={o} value={o.trim()}>{o}</option>)}
                </select>)
              : f.type === 'YES_NO' ? (
                <select id={id} style={inp} value={v} onChange={e => set(f.key, e.target.value)}>
                  <option value="">Choose...</option><option value="YES">Yes</option><option value="NO">No</option>
                </select>)
              : <input id={id} style={inp} type={f.type === 'DATE' ? 'date' : 'text'} inputMode={f.type === 'NUMBER' ? 'decimal' : undefined}
                  value={v} maxLength={f.type === 'NUMBER' ? 20 : 200} onChange={e => set(f.key, e.target.value)} />}
          </div>
        )
      })}
      {(error || serverError) && (
        <div role="alert" style={{ marginBottom: 14, padding: '10px 14px', borderRadius: 8, background: 'var(--hf-danger-soft)', color: 'var(--hf-danger-text)', fontSize: 13 }}>{error || serverError}</div>
      )}
      <button type="submit" style={{ ...primary, opacity: pending ? 0.6 : 1 }} disabled={pending}>{pending ? 'Sending...' : submitLabel}</button>
    </form>
  )
}
