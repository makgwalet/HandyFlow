// src/pages/portal/PortalAuth.tsx — signing in to a portal, taking up an invitation, and a forgotten password. One set of pages for every portal in doors.ts.
import { useState, type FormEvent, type ReactNode } from 'react'
import { Link, Navigate, useLocation, useNavigate, useParams, useSearchParams } from 'react-router-dom'
import { useMutation, useQuery } from '@tanstack/react-query'
import { Check } from 'lucide-react'
import { portalAccountClient as api, portalError } from '../../api/portalClient'
import { usePortalAuthStore } from '../../store/portalAuth.store'
import { PasswordField, TextField } from '../../components/ui/fields'
import { Skeleton } from '../../components/ui/Skeleton'
import { StepTitle, Wrong } from '../auth/parts'
import { emailLooksRight } from '../auth/signupModules'
import { findDoor, forgotPath, minimum, safeReturn, sharedForgotPath, type Door } from './doors'
import './portal.css'

/** The page around the form: the same background as the staff sign-in, but it names the portal and says what is behind it. */
export function PortalAuthPage({ door, children }: { door: Door; children: ReactNode }) {
  return (
    <div className="hf-auth hf-portal-auth">
      <header><span className="hf-auth-brand"><span aria-hidden="true"><door.Icon size={22} /></span>{door.title}</span></header>
      <main className="hf-auth-card">{children}</main>
      <aside aria-label={`About the ${door.title.toLowerCase()}`}>
        <p className="say">{door.say}</p>
        <ul>{door.points.map(p => <li key={p}><span aria-hidden="true"><Check size={20} /></span><div className="one">{p}</div></li>)}</ul>
        <p className="by">Powered by HandyFlow</p>
      </aside>
    </div>
  )
}

/** The servers of the portals name the person's id in three ways. */
interface SignedIn { token: string; portalUserId?: string; userId?: string; id?: string; email: string; fullName: string }
function useEnter() {
  const setAuth = usePortalAuthStore(s => s.setAuth)
  return (r: SignedIn) => setAuth(r.token, { portalUserId: r.portalUserId ?? r.userId ?? r.id ?? '', email: r.email, fullName: r.fullName })
}

const useDoor = (given: Door | undefined) => { const { door } = useParams(); return given ?? findDoor(door) }

export function PortalSignInPage({ door }: { door: Door }) {
  const [params] = useSearchParams()
  const navigate = useNavigate(), enter = useEnter()
  const { token, user, logout } = usePortalAuthStore()
  const [email, setEmail] = useState(''), [password, setPassword] = useState('')
  const [tried, setTried] = useState(false)
  const next = safeReturn(door, params.get('next'))
  const go = useMutation({
    mutationFn: async () => (await api.post(door.api.login, { email: email.trim(), password })).data as SignedIn,
    onSuccess: r => { enter(r); navigate(next, { replace: true }) },
  })
  const invite = params.get('token')
  if (invite) return <Navigate to={`${door.accept}?token=${encodeURIComponent(invite)}`} replace />   // older emails and links led here

  const problems = { email: emailLooksRight(email) ? null : 'Enter your email address.', password: password ? null : 'Enter your password.' }
  const submit = (e: FormEvent) => { e.preventDefault(); setTried(true); if (!problems.email && !problems.password) go.mutate() }
  return (
    <PortalAuthPage door={door}>
      <form className="hf-form" noValidate onSubmit={submit}>
        <h1>Sign in</h1>
        {params.get('ended') && !go.isError && <div role="status" className="hf-say info">You were signed out. Sign in again to go on.</div>}
        {token && user && !go.isPending && (
          <div className="hf-say info hf-portal-known"><span>You are signed in as <strong>{user.email || user.fullName}</strong>.</span>
            <span className="do"><Link to={next} className="hf-btn secondary">Go on</Link><button type="button" className="hf-btn secondary" onClick={logout}>Not you?</button></span></div>
        )}
        <TextField label="Email address" type="email" autoComplete="username" value={email} onChange={setEmail} required autoFocus problem={tried ? problems.email : null} />
        <PasswordField autoComplete="current-password" value={password} onChange={setPassword} required problem={tried ? problems.password : null} />
        <Wrong error={go.isError ? portalError(go.error, 'That email address or password is not right.') : null} />
        <button type="submit" className="hf-btn primary full" disabled={go.isPending}>{go.isPending ? 'Signing in…' : 'Sign in'}</button>
        <p className="hint"><Link to={forgotPath(door)}>Forgot your password?</Link></p>
        <p className="hint">New here? Open the link in your invitation email. No invitation yet? Ask {door.ask}.</p>
      </form>
    </PortalAuthPage>
  )
}

/** What the projects portal can tell about an invitation before it is taken up. */
interface Invite { clientName: string; email: string; contactName: string | null; invitedByName: string | null; existingAccount: boolean }

export function PortalAcceptInvitePage({ door }: { door: Door }) {
  const token = useSearchParams()[0].get('token') ?? ''
  const about = useQuery({ queryKey: ['portal-invite', door.key, token], enabled: !!token && !!door.api.invite, retry: false,
    queryFn: async () => (await api.get(door.api.invite!, { params: { token } })).data as Invite })
  if (!token) return <DeadLink door={door} text="Part of the address is missing. Open the link in the invitation email again." />
  if (about.isError) return <DeadLink door={door} text={portalError(about.error, 'This invitation has expired or was used already.')} />
  if (door.api.invite && !about.data) return <PortalAuthPage door={door}><Skeleton shape="form" count={2} label="Opening your invitation" /></PortalAuthPage>
  return <AcceptForm door={door} token={token} invite={about.data} />
}

const DeadLink = ({ door, text }: { door: Door; text: string }) => (
  <PortalAuthPage door={door}>
    <div className="hf-form">
      <h1>This link does not work</h1>
      <p role="alert">{text}</p>
      <p className="hint">Need a new invitation? Ask {door.ask}.</p>
      <Link to={door.login} className="hf-btn secondary full">Go to sign in</Link>
    </div>
  </PortalAuthPage>
)

/** Somebody new chooses a password. Somebody who already has a portal login, from any portal, gives that password instead; the server says which it is. */
function AcceptForm({ door, token, invite }: { door: Door; token: string; invite?: Invite }) {
  const navigate = useNavigate(), enter = useEnter()
  const [known, setKnown] = useState(invite?.existingAccount ?? false)
  const [name, setName] = useState(invite?.contactName ?? ''), [password, setPassword] = useState(''), [idLast4, setIdLast4] = useState('')
  const [tried, setTried] = useState(false)
  const go = useMutation({
    mutationFn: async () => (await api.post(door.api.register, { inviteToken: token, password, ...(door.idCheck ? { idLast4: idLast4.trim() } : { fullName: name.trim() }) })).data as SignedIn,
    onSuccess: r => { enter(r); navigate(door.home, { replace: true }) },
    onError: e => { if (!known && hasLogin(e)) { setKnown(true); setPassword(''); setTried(false); go.reset() } },
  })
  const min = minimum(door)
  const problems = {
    name: known || door.idCheck || name.trim() ? null : 'Enter your name.',
    id: !door.idCheck || idLast4.trim().length === 4 ? null : 'Enter the last 4 characters of your ID or passport number.',
    password: known ? (password ? null : 'Enter your password.') : password.length < min ? `Use at least ${min} characters.` : null,
  }
  const submit = (e: FormEvent) => { e.preventDefault(); setTried(true); if (!problems.name && !problems.id && !problems.password) go.mutate() }
  const wrong = go.isError ? (known && hasLogin(go.error) ? 'That is not the password of your portal login. Try again, or choose a new one with the link below.' : portalError(go.error, 'This invitation has expired or was used already.')) : null
  return (
    <PortalAuthPage door={door}>
      <form className="hf-form" noValidate onSubmit={submit}>
        {known ? <StepTitle key="title-known">You already have a login</StepTitle> : <h1 key="title-new">Set up your login</h1>}
        {invite && <p className="lead">{invite.invitedByName ? `${invite.invitedByName} invited ` : 'This invitation is for '}<strong>{invite.email}</strong> to follow the projects of {invite.clientName}.</p>}
        <p className="lead">{known ? 'This email address is used in another HandyFlow portal. Enter that password, and this portal is added to the same login.' : 'Choose a password. Next time you sign in with your email address.'}</p>
        {!known && !door.idCheck && <TextField label="Your name" autoComplete="name" value={name} onChange={setName} required autoFocus maxLength={200} problem={tried ? problems.name : null} />}
        {door.idCheck && <TextField label="Last 4 characters of your ID or passport number" autoComplete="off" value={idLast4} onChange={setIdLast4} required autoFocus={!known} maxLength={4} problem={tried ? problems.id : null} />}
        <PasswordField key={known ? 'known' : 'new'} label={known ? 'Password of your portal login' : 'Choose a password'} autoComplete={known ? 'current-password' : 'new-password'} value={password} onChange={setPassword}
          required maxLength={72} hint={known ? undefined : `At least ${min} characters.`} problem={tried ? problems.password : null} />
        <Wrong error={wrong} />
        <button type="submit" className="hf-btn primary full" disabled={go.isPending}>{go.isPending ? 'One moment…' : known ? 'Add this portal' : 'Create my login'}</button>
        {known && <p className="hint"><Link to={sharedForgotPath(door)}>Forgot that password?</Link> Come back to this link afterwards.</p>}
        {!known && <p className="hint">Did this before? <Link to={door.login}>Sign in</Link></p>}
      </form>
    </PortalAuthPage>
  )
}

/** Five of the portals say it with another code than the rest. */
function hasLogin(e: unknown): boolean {
  const d = (e as { response?: { data?: { errorCode?: string; message?: string } } })?.response?.data
  return d?.errorCode === 'ACCOUNT_EXISTS' || /account already exists/i.test(d?.message ?? '')
}

/** A module's own call belongs to that module's own page; the pages under /portal-login/ use the shared ones. */
const accountUrl = (d: Door, what: 'forgot' | 'reset', page: string) => (page.startsWith('/portal-login/') ? undefined : d.api[what]) ?? `/api/v1/portal/account/${d.key}/${what}-password`

/** The answer is the same whether or not the address is known. */
export function PortalForgotPasswordPage({ door: given }: { door?: Door }) {
  const door = useDoor(given), { pathname } = useLocation()
  const [email, setEmail] = useState(''), [tried, setTried] = useState(false)
  const ask = useMutation({ mutationFn: () => api.post(accountUrl(door!, 'forgot', pathname), { email: email.trim() }) })
  if (!door) return <Navigate to="/login" replace />
  if (ask.isSuccess) return (
    <PortalAuthPage door={door}>
      <div className="hf-form">
        <StepTitle>Look in your mailbox</StepTitle>
        <p>If <strong>{email.trim()}</strong> has a portal login, a link is on its way. It works for 15 minutes. Look in your spam folder too.</p>
        <Link to={door.login} className="hf-btn secondary full">Back to sign in</Link>
      </div>
    </PortalAuthPage>
  )
  return (
    <PortalAuthPage door={door}>
      <form className="hf-form" noValidate onSubmit={e => { e.preventDefault(); setTried(true); if (emailLooksRight(email)) ask.mutate() }}>
        <h1>Reset your password</h1>
        <p className="lead">We send you a link to choose a new one.</p>
        <TextField label="Email address" type="email" autoComplete="username" value={email} onChange={setEmail} required autoFocus problem={tried && !emailLooksRight(email) ? 'Enter your email address.' : null} />
        <Wrong error={ask.isError ? portalError(ask.error) : null} />
        <button type="submit" className="hf-btn primary full" disabled={ask.isPending}>{ask.isPending ? 'Sending…' : 'Send me a link'}</button>
        <p className="hint"><Link to={door.login}>Back to sign in</Link></p>
      </form>
    </PortalAuthPage>
  )
}

export function PortalResetPasswordPage({ door: given }: { door?: Door }) {
  const door = useDoor(given), { pathname } = useLocation()
  const token = useSearchParams()[0].get('token') ?? ''
  const logout = usePortalAuthStore(s => s.logout)
  const [password, setPassword] = useState(''), [tried, setTried] = useState(false)
  const reset = useMutation({ mutationFn: () => api.post(accountUrl(door!, 'reset', pathname), { token, newPassword: password }), onSuccess: logout })
  if (!door) return <Navigate to="/login" replace />
  if (!token) return (
    <PortalAuthPage door={door}>
      <div className="hf-form" role="alert">
        <h1>This link does not work</h1>
        <p>Part of the address is missing. Open the link in the email again, or ask for a new one.</p>
        <Link to={forgotPath(door)} className="hf-btn primary full">Ask for a new link</Link>
      </div>
    </PortalAuthPage>
  )
  if (reset.isSuccess) return (
    <PortalAuthPage door={door}>
      <div className="hf-form">
        <StepTitle>Your password is changed</StepTitle>
        <p>You are signed out on every device. Sign in with the new password. It works for every HandyFlow portal you use with this email address.</p>
        <Link to={door.login} className="hf-btn primary full">Sign in</Link>
      </div>
    </PortalAuthPage>
  )
  const min = minimum(door), short = password.length < min ? `Use at least ${min} characters.` : null
  return (
    <PortalAuthPage door={door}>
      <form className="hf-form" noValidate onSubmit={e => { e.preventDefault(); setTried(true); if (!short) reset.mutate() }}>
        <h1>Choose a new password</h1>
        <PasswordField label="New password" autoComplete="new-password" value={password} onChange={setPassword} problem={tried ? short : null} hint={`At least ${min} characters.`} maxLength={72} required autoFocus />
        <Wrong error={reset.isError ? portalError(reset.error, 'This link has expired or was used already.') : null} />
        <button type="submit" className="hf-btn primary full" disabled={reset.isPending}>{reset.isPending ? 'One moment…' : 'Change my password'}</button>
        {reset.isError && <p className="hint"><Link to={forgotPath(door)}>Ask for a new link</Link></p>}
      </form>
    </PortalAuthPage>
  )
}
