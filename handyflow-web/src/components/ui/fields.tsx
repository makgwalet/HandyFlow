// src/components/ui/fields.tsx — a label that belongs to its box. The hint and what is wrong are read out with the box.
import { useId, useState, type ReactNode } from 'react'
import './ui.css'

export interface FieldProps {
  label: string
  value: string
  onChange: (value: string) => void
  onBlur?: () => void
  hint?: ReactNode
  /** What is wrong with it, in words that say how to put it right. */
  problem?: string | null
  /** A button beside the box. */
  after?: ReactNode
  /** Given by useForm; the summary of problems leads to it. */
  id?: string
  /** Takes the whole width of its group. */
  full?: boolean
}
type Rest<E> = Omit<E, keyof FieldProps | 'aria-invalid' | 'aria-describedby'>

function useField({ id: given, hint, problem }: Pick<FieldProps, 'id' | 'hint' | 'problem'>) {
  const own = useId(), id = given ?? own
  return { id, said: { 'aria-invalid': problem ? true as const : undefined, 'aria-describedby': [hint && `${id}h`, problem && `${id}p`].filter(Boolean).join(' ') || undefined } }
}

/** The frame, for a control that is not in this file. `children` is the control, with this `id`. */
export function Field({ id, label, hint, problem, after, required, full, children }: Pick<FieldProps, 'label' | 'hint' | 'problem' | 'after' | 'full'> & { id: string; required?: boolean; children: ReactNode }) {
  return (
    <div className={`hf-field2${full ? ' full' : ''}`}>
      <label htmlFor={id}>{label}{required === false && <span className="opt"> (optional)</span>}</label>
      {after ? <div className="with-button">{children}{after}</div> : children}
      {hint && <span className="hint" id={`${id}h`}>{hint}</span>}
      {problem && <span className="problem" id={`${id}p`}>{problem}</span>}
    </div>
  )
}

export function TextField({ label, value, onChange, onBlur, hint, problem, after, id: given, full, ...input }: FieldProps & Rest<React.InputHTMLAttributes<HTMLInputElement>>) {
  const { id, said } = useField({ id: given, hint, problem })
  return <Field {...{ id, label, hint, problem, after, full }}><input {...input} id={id} value={value} onChange={e => onChange(e.target.value)} onBlur={onBlur} {...said} /></Field>
}

/** One box with a button to look at what was typed, instead of typing it twice. */
export function PasswordField({ label = 'Password', ...p }: Omit<Parameters<typeof TextField>[0], 'label' | 'type' | 'after'> & { label?: string }) {
  const [shown, setShown] = useState(false)
  return <TextField label={label} {...p} type={shown ? 'text' : 'password'}
    after={<button type="button" className="hf-btn secondary" aria-pressed={shown} onClick={() => setShown(s => !s)}>{shown ? 'Hide' : 'Show'}<span className="hf-sr-only"> password</span></button>} />
}

export function TextAreaField({ label, value, onChange, onBlur, hint, problem, after, id: given, full, ...area }: FieldProps & Rest<React.TextareaHTMLAttributes<HTMLTextAreaElement>>) {
  const { id, said } = useField({ id: given, hint, problem })
  return <Field {...{ id, label, hint, problem, after, full }}><textarea rows={3} {...area} id={id} value={value} onChange={e => onChange(e.target.value)} onBlur={onBlur} {...said} /></Field>
}

export type Option = string | { value: string; label: string; disabled?: boolean }

/** For a fixed list of about thirty or fewer. Longer lists, and records such as customers, use Lookup. */
export function SelectField({ label, value, onChange, onBlur, hint, problem, after, id: given, full, options, none, ...select }: FieldProps & Rest<React.SelectHTMLAttributes<HTMLSelectElement>> & { options: Option[]; /** The words for "nothing chosen"; without them something is always chosen. */ none?: string }) {
  const { id, said } = useField({ id: given, hint, problem })
  const list = options.map(o => typeof o === 'string' ? { value: o, label: o } : o)
  return (
    <Field {...{ id, label, hint, problem, after, full }}>
      <select {...select} id={id} value={value} onChange={e => onChange(e.target.value)} onBlur={onBlur} {...said}>
        {none !== undefined && <option value="">{none}</option>}
        {/* What was saved before the list changed is still shown. */}
        {value && !list.some(o => o.value === value) && <option value={value}>{value}</option>}
        {list.map(o => <option key={o.value} value={o.value} disabled={'disabled' in o ? o.disabled : undefined}>{o.label}</option>)}
      </select>
    </Field>
  )
}

export function TickField({ label, checked, onChange, hint, problem, id: given, ...input }: { label: ReactNode; checked: boolean; onChange: (checked: boolean) => void } & Pick<FieldProps, 'hint' | 'problem' | 'id'> & Omit<React.InputHTMLAttributes<HTMLInputElement>, 'onChange' | 'checked' | 'type' | 'id'>) {
  const { id, said } = useField({ id: given, hint, problem })
  return (
    <div className="hf-field2 full">
      <label className="hf-tick" htmlFor={id}><input {...input} type="checkbox" id={id} checked={checked} onChange={e => onChange(e.target.checked)} {...said} /><span>{label}</span></label>
      {hint && <span className="hint" id={`${id}h`}>{hint}</span>}
      {problem && <span className="problem" id={`${id}p`}>{problem}</span>}
    </div>
  )
}
