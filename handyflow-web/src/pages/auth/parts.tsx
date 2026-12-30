// src/pages/auth/parts.tsx — the pieces that the pages before signing in share.
import { useEffect, useRef, type ReactNode } from 'react'
import { Link } from 'react-router-dom'
import { Building2, HardHat, MapPin, Receipt, ShieldCheck } from 'lucide-react'
import { errorMessage } from '../../store/toast.store'
import '../../components/ui/ui.css'
import './auth.css'

export function AuthPage({ children, wide = false }: { children: ReactNode; wide?: boolean }) {
  return (
    <div className={`hf-auth${wide ? ' wide' : ''}`}>
      <header><Link to="/login" className="hf-auth-brand"><span aria-hidden="true"><Building2 size={22} /></span>HandyFlow</Link></header>
      <main className="hf-auth-card">{children}</main>
      <aside aria-label="About HandyFlow">
        <p className="say">The office, the yard and the field in one place.</p>
        <ul>{ABOUT.map(([Icon, title, text]) => <li key={title}><span aria-hidden="true"><Icon size={20} /></span><div><strong>{title}</strong>{text}</div></li>)}</ul>
      </aside>
    </div>
  )
}

/** Only what the product does today. No numbers of customers and no quotes. */
const ABOUT: [typeof Building2, string, string][] = [
  [HardHat, 'Made for work outside the office', 'Machines, vehicles, fuel, guards, farms and building sites.'],
  [Receipt, 'Made for South Africa', 'Quotes and invoices with VAT, payroll with PAYE, UIF and SDL.'],
  [MapPin, 'One branch or many', 'You decide who sees which branch.'],
  [ShieldCheck, 'Only what you need', 'Choose your modules now and add others when you grow.'],
]

/** Takes the focus when it appears, so that a keyboard or screen reader follows from one step to the next. */
export function StepTitle({ children, level = 1 }: { children: ReactNode; level?: 1 | 2 }) {
  const ref = useRef<HTMLHeadingElement>(null)
  useEffect(() => { ref.current?.focus() }, [])
  const H = level === 1 ? 'h1' : 'h2'
  return <H ref={ref} tabIndex={-1}>{children}</H>
}

/** What went wrong with what the person just did. It stays until they try again. */
export const Wrong = ({ error }: { error: unknown }) => error ? <div role="alert" className="hf-say bad">{typeof error === 'string' ? error : errorMessage(error)}</div> : null

