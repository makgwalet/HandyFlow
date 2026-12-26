// src/pages/auth/parts.tsx — the pieces that the pages before signing in share.
import { useEffect, useId, useRef, useState, type ReactNode } from 'react'
import { Link } from 'react-router-dom'
import { Building2 } from 'lucide-react'
import { errorMessage } from '../../store/toast.store'
import '../billing/billing.css'   // the button look, .hf-btn
import './auth.css'

export function AuthPage({ children, wide = false }: { children: ReactNode; wide?: boolean }) {
  return (
    <main className="hf-auth">
      <Link to="/login" className="hf-auth-brand"><span aria-hidden="true"><Building2 size={19} /></span>HandyFlow</Link>
      <div className={`hf-auth-card${wide ? ' wide' : ''}`}>{children}</div>
    </main>
  )
}

/** Takes the focus when it appears, so that a keyboard or screen reader follows from one step to the next. */
export function StepTitle({ children, level = 1 }: { children: ReactNode; level?: 1 | 2 }) {
  const ref = useRef<HTMLHeadingElement>(null)
  useEffect(() => { ref.current?.focus() }, [])
  const H = level === 1 ? 'h1' : 'h2'
  return <H ref={ref} tabIndex={-1}>{children}</H>
}

type InputProps = Omit<React.InputHTMLAttributes<HTMLInputElement>, 'id' | 'onChange'>

/** A label that belongs to its box, with the hint and what is wrong read out with it. */
export function TextField({ label, value, onChange, hint, bad, after, ...input }: InputProps & { label: string; value: string; onChange: (v: string) => void; hint?: ReactNode; bad?: string | null; after?: ReactNode }) {
  const id = useId()
  const box = <input id={id} value={value} onChange={e => onChange(e.target.value)} aria-invalid={bad ? true : undefined} aria-describedby={[hint && `${id}h`, bad && `${id}b`].filter(Boolean).join(' ') || undefined} {...input} />
  return (
    <div className="hf-ask">
      <label htmlFor={id}>{label}</label>
      {after ? <div className="hf-with-button">{box}{after}</div> : box}
      {hint && <span className="hint" id={`${id}h`}>{hint}</span>}
      {bad && <span className="bad" id={`${id}b`}>{bad}</span>}
    </div>
  )
}

/** One box with a button to look at what was typed, instead of typing it twice. */
export function PasswordField({ label = 'Password', ...p }: Omit<Parameters<typeof TextField>[0], 'label' | 'type' | 'after'> & { label?: string }) {
  const [shown, setShown] = useState(false)
  return <TextField label={label} {...p} type={shown ? 'text' : 'password'}
    after={<button type="button" className="hf-btn secondary" aria-pressed={shown} onClick={() => setShown(s => !s)}>{shown ? 'Hide' : 'Show'}<span className="hf-sr-only"> password</span></button>} />
}

/** What went wrong with what the person just did. It stays until they try again. */
export const Wrong = ({ error }: { error: unknown }) => error ? <div role="alert" className="hf-say bad">{typeof error === 'string' ? error : errorMessage(error)}</div> : null

export const codeOf = (e: unknown) => (e as { response?: { data?: { errorCode?: string } } })?.response?.data?.errorCode
