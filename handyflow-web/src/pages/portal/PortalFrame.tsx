// src/pages/portal/PortalFrame.tsx — what stands around every signed-in portal page: which portal it is, who is signed in, their password, and signing out.
// The portal is known from the address (doors.ts), so a page only gives its content.
import { useEffect, useRef, useState, type ReactNode } from 'react'
import { Link, Navigate, useLocation, useNavigate } from 'react-router-dom'
import { useMutation } from '@tanstack/react-query'
import { ArrowLeft, ChevronDown, ChevronRight, FolderOpen, KeyRound, LogOut } from 'lucide-react'
import { portalAccountClient, portalError } from '../../api/portalClient'
import { usePortalAuthStore } from '../../store/portalAuth.store'
import { toast } from '../../store/toast.store'
import { Dialog } from '../../components/ui/Dialog'
import { PasswordField } from '../../components/ui/fields'
import { EmptyState } from '../../components/ui/EmptyState'
import { ErrorState } from '../../components/ui/ErrorState'
import { Skeleton } from '../../components/ui/Skeleton'
import { Wrong } from '../auth/parts'
import { minimum, type Door } from './doors'
import { CHOSEN, useDoorHere, usePortalSignOut } from './session'
import './portal.css'

/** Only for someone who is signed in to a portal. Others sign in first and come back to the same page. */
export function PortalRoute({ children }: { children: ReactNode }) {
  const token = usePortalAuthStore(s => s.token), { pathname, search } = useLocation(), d = useDoorHere()
  if (!token) return <Navigate to={pathname === d.home ? d.login : `${d.login}?next=${encodeURIComponent(pathname + search)}`} replace />
  return <>{children}</>
}

export function PortalFrame({ children, back, tabs, right, width = 1080 }: {
  children: ReactNode
  /** Where "back" leads, or what it does. */
  back?: { label: string; to?: string; onClick?: () => void }
  tabs?: { id: string; label: string; count?: number; on: boolean; onClick: () => void }[]
  /** Something beside the name, such as the choice of a client. */
  right?: ReactNode
  width?: number
}) {
  const d = useDoorHere()
  return (
    <div className="hf-portal">
      <a href="#portal-page" className="hf-portal-skip">Go to the page</a>
      <header className="hf-portal-top">
        <div style={{ maxWidth: width }}>
          <Link to={d.home} className="hf-portal-brand"><span aria-hidden="true"><d.Icon size={19} /></span><strong>{d.title}</strong></Link>
          {right && <div className="hf-portal-right">{right}</div>}
          <Account door={d} />
        </div>
      </header>
      {tabs && (
        <nav className="hf-portal-tabs" aria-label="Sections"><div style={{ maxWidth: width }}>
          {tabs.map(t => <button key={t.id} type="button" aria-current={t.on ? 'page' : undefined} onClick={t.onClick}>{t.label}{!!t.count && <span className="n">{t.count}</span>}</button>)}
        </div></nav>
      )}
      <main id="portal-page" tabIndex={-1} style={{ maxWidth: width }}>
        {back && (back.to
          ? <Link to={back.to} className="hf-portal-back"><ArrowLeft size={16} aria-hidden="true" />{back.label}</Link>
          : <button type="button" onClick={back.onClick} className="hf-portal-back"><ArrowLeft size={16} aria-hidden="true" />{back.label}</button>)}
        {children}
      </main>
    </div>
  )
}

function Account({ door: d }: { door: Door }) {
  const user = usePortalAuthStore(s => s.user), signOut = usePortalSignOut()
  const [open, setOpen] = useState(false), [changing, setChanging] = useState(false)
  const box = useRef<HTMLDivElement>(null)
  useEffect(() => {
    if (!open) return
    const away = (e: Event) => { if (e instanceof KeyboardEvent ? e.key === 'Escape' : !box.current?.contains(e.target as Node)) setOpen(false) }
    document.addEventListener('pointerdown', away); document.addEventListener('keydown', away)
    return () => { document.removeEventListener('pointerdown', away); document.removeEventListener('keydown', away) }
  }, [open])
  const name = user?.fullName || user?.email || 'My login'
  return (
    <div className="hf-portal-me" ref={box}>
      <button type="button" aria-expanded={open} onClick={() => setOpen(o => !o)}><span className="face" aria-hidden="true">{name.charAt(0).toUpperCase()}</span><span className="name">{name}</span><ChevronDown size={16} aria-hidden="true" /></button>
      {open && (
        <div className="menu">
          <p><strong>{name}</strong>{user?.email && user.email !== name && <span>{user.email}</span>}</p>
          <button type="button" onClick={() => { setOpen(false); setChanging(true) }}><KeyRound size={17} aria-hidden="true" />Change password</button>
          <button type="button" onClick={signOut}><LogOut size={17} aria-hidden="true" />Sign out</button>
        </div>
      )}
      {changing && <ChangePassword door={d} onClose={() => setChanging(false)} />}
    </div>
  )
}

export function ChangePassword({ door: d, onClose }: { door: Door; onClose: () => void }) {
  const [current, setCurrent] = useState(''), [next, setNext] = useState(''), [tried, setTried] = useState(false)
  const min = minimum(d)
  const change = useMutation({
    mutationFn: async () => (await portalAccountClient.post(`/api/v1/portal/account/${d.key}/change-password`, { currentPassword: current, newPassword: next })).data as { token: string },
    onSuccess: r => {
      const user = usePortalAuthStore.getState().user
      if (user) usePortalAuthStore.getState().setAuth(r.token, user)   // the old token stopped working
      toast.success('Password changed. Your other devices are signed out.')
      onClose()
    },
  })
  const problems = { current: current ? null : 'Enter your current password.', next: next.length < min ? `Use at least ${min} characters.` : null }
  return (
    <Dialog title="Change password" onClose={onClose} busy={change.isPending}>
      <form className="hf-form" noValidate onSubmit={e => { e.preventDefault(); setTried(true); if (!problems.current && !problems.next) change.mutate() }}>
        <PasswordField label="Current password" autoComplete="current-password" value={current} onChange={setCurrent} problem={tried ? problems.current : null} />
        <PasswordField label="New password" autoComplete="new-password" value={next} onChange={setNext} maxLength={72} hint={`At least ${min} characters.`} problem={tried ? problems.next : null} />
        <Wrong error={change.isError ? portalError(change.error) : null} />
        <button type="submit" className="hf-btn primary full" disabled={change.isPending}>{change.isPending ? 'One moment…' : 'Change password'}</button>
      </form>
    </Dialog>
  )
}

export interface PickerRow { id: string; name: string; note?: ReactNode; badge?: ReactNode }

/** The first page of a portal where somebody may look after more than one client: a list to choose from. */
export function PortalPicker({ title, text, rows, loading, error, onRetry, to, emptyTitle, emptyText }: {
  title?: string; text: string; rows: PickerRow[]; loading: boolean; error?: unknown; onRetry?: () => void; /** The page of one of them. */ to: (id: string) => string; emptyTitle: string; emptyText: string
}) {
  const navigate = useNavigate()
  const first = usePortalAuthStore(s => s.user)?.fullName?.trim().split(/\s+/)[0]
  return (
    <>
      <div className="hf-portal-head"><h1>{title ?? (first && !first.includes('@') ? `Welcome back, ${first}` : 'Welcome back')}</h1>{rows.length > 0 && <p>{text}</p>}</div>
      {loading ? <Skeleton shape="rows" count={3} />
        : error ? <ErrorState title="Your accounts could not be loaded" text={portalError(error)} onRetry={onRetry} />
        : rows.length === 0 ? <div className="hf-portal-card"><EmptyState icon={<FolderOpen size={26} />} title={emptyTitle} text={emptyText} /></div>
        : <ul className="hf-portal-pick">{rows.map(r => (
          <li key={r.id}><button type="button" onClick={() => navigate(to(r.id), { state: CHOSEN })}><span className="face" aria-hidden="true">{r.name.charAt(0).toUpperCase()}</span>
            <span className="text"><strong>{r.name}</strong>{r.note && <span>{r.note}</span>}{r.badge && <span className="badge">{r.badge}</span>}</span><ChevronRight size={18} aria-hidden="true" /></button></li>
        ))}</ul>}
    </>
  )
}
