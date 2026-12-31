// @vitest-environment jsdom
// Signing in, invitations, forgotten passwords and the frame, for every portal: the pages are shared, so each door is tried.
import { readFileSync } from 'node:fs'
import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest'
import { render, screen, fireEvent, waitFor, cleanup } from '@testing-library/react'
import { MemoryRouter, Route, Routes, useLocation } from 'react-router-dom'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'

const { get, post } = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn() }))
vi.mock('../../api/portalClient', async real => ({ ...(await real<object>()), portalAccountClient: { get, post } }))
import { signedOutBy } from '../../api/portalClient'
import { usePortalAuthStore } from '../../store/portalAuth.store'
import { DOORS, door, doorAt, forgotPath, minimum, safeReturn } from './doors'
import { PortalAcceptInvitePage, PortalForgotPasswordPage, PortalResetPasswordPage, PortalSignInPage } from './PortalAuth'
import { PortalFrame, PortalRoute } from './PortalFrame'

const Where = () => { const l = useLocation(); return <p>at {l.pathname + l.search}</p> }
function open(path: string) {
  const queries = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  render(<QueryClientProvider client={queries}><MemoryRouter initialEntries={[path]}><Routes>
    {DOORS.map(d => <Route key={d.login} path={d.login} element={<PortalSignInPage door={d} />} />)}
    {DOORS.map(d => <Route key={d.accept} path={d.accept} element={<PortalAcceptInvitePage door={d} />} />)}
    {DOORS.filter(d => d.forgotPage).map(d => <Route key={d.key} path={d.forgotPage} element={<PortalForgotPasswordPage door={d} />} />)}
    <Route path="/portal-login/:door/forgot-password" element={<PortalForgotPasswordPage />} />
    <Route path="/portal-login/:door/reset-password" element={<PortalResetPasswordPage />} />
    <Route path="/accountant/portal/reset-password" element={<PortalResetPasswordPage door={door('accountant')} />} />
    <Route path="/legal-practice/portal/home" element={<PortalRoute><PortalFrame><Where /></PortalFrame></PortalRoute>} />
    <Route path="*" element={<Where />} />
  </Routes></MemoryRouter></QueryClientProvider>)
  return queries
}
const type = (label: string | RegExp, value: string) => fireEvent.change(screen.getByLabelText(label), { target: { value } })
const press = (name: string | RegExp) => fireEvent.click(screen.getByRole('button', { name }))
const refuse = (status: number, errorCode: string, message: string) => ({ response: { status, data: { errorCode, message } } })
const me = { token: 'jwt', portalUserId: 'p1', email: 'thandi@example.com', fullName: 'Thandi Mokoena' }

beforeEach(() => { get.mockReset(); post.mockReset(); usePortalAuthStore.setState({ token: null, user: null }) })
afterEach(cleanup)

describe('the list of portals', () => {
  it('has no two doors with the same address, and no address outside its portal', () => {
    const all = DOORS.flatMap(d => [d.login, d.accept])
    expect(new Set(all).size).toBe(all.length)
    for (const d of DOORS) expect(doorAt(d.home)?.key, d.key).toBe(d.key)
    expect(doorAt('/training-provider/portal/learner/home')?.key).toBe('learner')
    expect(doorAt('/payroll-bureau/portal/clients/1')?.key).toBe('payroll')
    expect(doorAt('/invoicing')).toBeUndefined()
  })

  it('comes back only to the same portal', () => {
    const d = door('legal')
    expect(safeReturn(d, '/legal-practice/portal/home?tab=2')).toBe('/legal-practice/portal/home?tab=2')
    for (const bad of [null, '', 'https://evil.example', '//evil.example', '/legal-practice/portal//evil', '/legal-practice/portal\\evil', '/admin', '/legal-practice/portalx', d.login]) expect(safeReturn(d, bad)).toBe(d.home)
  })

  it('has every signed-in address of the app behind the portal sign-in', () => {
    const app = readFileSync('src/App.tsx', 'utf8')
    for (const d of DOORS) expect(app, d.key).toMatch(new RegExp(`path="${d.home}" element=\\{\\s*<PortalRoute>`))
  })
})

describe('which answers end a sign-in', () => {
  const answer = (status: number, errorCode?: string, url = '/api/v1/fuel/portal/accounts') => ({ response: { status, data: { errorCode } }, config: { url } })
  it('a dead token does, a record without access does not, and a wrong password stays on the page', () => {
    expect(signedOutBy(answer(401))).toBe(true)
    expect(signedOutBy(answer(403))).toBe(true)
    expect(signedOutBy(answer(403, 'NO_ACCESS'))).toBe(false)
    expect(signedOutBy(answer(404))).toBe(false)
    expect(signedOutBy({ config: { url: '/x' } })).toBe(false)
    for (const url of ['/api/v1/fuel/portal/auth/login', '/api/v1/training-provider/portal/learner/auth/login', '/api/v1/portal/account/fuel/change-password']) expect(signedOutBy(answer(401, undefined, url)), url).toBe(false)
  })
})

describe.each(DOORS.map(d => [d.title, d] as const))('%s', (_, d) => {
  it('signs in at its own address and opens its first page', async () => {
    post.mockResolvedValue({ data: { token: 'jwt', userId: 'p1', email: me.email, fullName: me.fullName } })
    open(d.login)
    type('Email address', ' thandi@example.com '); type('Password', 'secret123'); press('Sign in')
    await waitFor(() => expect(usePortalAuthStore.getState().token).toBe('jwt'))
    expect(post).toHaveBeenCalledWith(d.api.login, { email: 'thandi@example.com', password: 'secret123' })
    expect(usePortalAuthStore.getState().user).toEqual({ portalUserId: 'p1', email: me.email, fullName: me.fullName })
    if (d.key !== 'legal') expect(await screen.findByText(`at ${d.home}`)).toBeTruthy()
  })

  it('leads to "forgot your password", which leads back', async () => {
    post.mockResolvedValue({ data: null })
    open(d.login)
    fireEvent.click(screen.getByRole('link', { name: 'Forgot your password?' }))
    type('Email address', 'thandi@example.com'); press('Send me a link')
    expect(await screen.findByText('Look in your mailbox')).toBeTruthy()
    expect(post).toHaveBeenCalledWith(d.api.forgot ?? `/api/v1/portal/account/${d.key}/forgot-password`, { email: 'thandi@example.com' })
    expect(screen.getByRole('link', { name: 'Back to sign in' }).getAttribute('href')).toBe(d.login)
  })
})

describe('signing in', () => {
  it('says what the server said, and does not send an empty form', async () => {
    open('/fuel/portal/login')
    press('Sign in')
    expect(screen.getByText('Enter your email address.')).toBeTruthy()
    expect(post).not.toHaveBeenCalled()
    post.mockRejectedValue(refuse(401, 'INVALID_CREDENTIALS', 'Invalid email or password'))
    type('Email address', 'a@b.co'); type('Password', 'x'); press('Sign in')
    expect((await screen.findByRole('alert')).textContent).toBe('Invalid email or password')
  })

  it('explains a session that ended and goes back to the page', async () => {
    post.mockResolvedValue({ data: me })
    open(`/legal-practice/portal/login?ended=1&next=${encodeURIComponent('/legal-practice/portal/home?tab=invoices')}`)
    expect(screen.getByText(/You were signed out/)).toBeTruthy()
    type('Email address', me.email); type('Password', 'secret123'); press('Sign in')
    expect(await screen.findByText('at /legal-practice/portal/home?tab=invoices')).toBeTruthy()
  })

  it('sends an old sign-in link with an invitation on to the invitation', async () => {
    open('/supplier-portal/login?token=t1')
    expect(await screen.findByText('Set up your login')).toBeTruthy()
  })
})

describe('an invitation', () => {
  it('makes a login for someone new', async () => {
    post.mockResolvedValue({ data: me })
    open('/warehousing/portal/auth/accept-invite?token=t1')
    type('Your name', ' Thandi '); type('Choose a password', 'short'); press('Create my login')
    expect(screen.getByLabelText('Choose a password').getAttribute('aria-invalid')).toBe('true')
    expect(post).not.toHaveBeenCalled()
    type('Choose a password', 'long-enough'); press('Create my login')
    expect(await screen.findByText('at /warehousing/portal')).toBeTruthy()
    expect(post).toHaveBeenCalledWith('/api/v1/warehousing/portal/auth/register', { inviteToken: 't1', password: 'long-enough', fullName: 'Thandi' })
  })

  it.each([refuse(409, 'ACCOUNT_EXISTS', 'An account already exists for this email.'), refuse(401, 'INVALID_CREDENTIALS', 'An account already exists for this email. Enter its current password to accept this invite.')])('asks someone who has a login for that password', async first => {
    post.mockRejectedValueOnce(first)
    open('/supplier-portal/register?token=t1')
    type('Your name', 'Thandi'); type('Choose a password', 'long-enough'); press('Create my login')
    expect(await screen.findByText('You already have a login')).toBeTruthy()
    expect(screen.queryByText('Set up your login')).toBeNull()
    expect(screen.queryByRole('alert')).toBeNull()                                    // it is not a mistake
    post.mockRejectedValueOnce(first)
    type('Password of your portal login', 'wrong'); press('Add this portal')
    expect((await screen.findByRole('alert')).textContent).toContain('not the password')
    expect(screen.getByRole('link', { name: 'Forgot that password?' }).getAttribute('href')).toBe('/portal-login/supplier/forgot-password')
    post.mockResolvedValueOnce({ data: me })
    type('Password of your portal login', 'my-old-1'); press('Add this portal')     // eight characters: the rule of ten is for a new one
    expect(await screen.findByText('at /supplier-portal')).toBeTruthy()
    expect(post).toHaveBeenLastCalledWith('/api/v1/supplier/portal/auth/register', { inviteToken: 't1', password: 'my-old-1', fullName: 'Thandi' })
  })

  it('asks an employee of a payroll client for part of the ID number', async () => {
    post.mockResolvedValue({ data: me })
    open('/payroll-bureau/portal/employee/accept-invite?token=t1')
    type(/Last 4 characters/, '12'); type('Choose a password', 'long-enough'); press('Create my login')
    expect(post).not.toHaveBeenCalled()
    type(/Last 4 characters/, '1234'); press('Create my login')
    expect(await screen.findByText('at /payroll-bureau/portal/employee')).toBeTruthy()
    expect(post).toHaveBeenCalledWith('/api/v1/payroll-bureau/portal/auth/employee-register', { inviteToken: 't1', password: 'long-enough', idLast4: '1234' })
  })

  it('sends somebody without access here yet to the shared reset, because the practice only writes to its own clients', async () => {
    post.mockRejectedValueOnce(refuse(401, 'INVALID_CREDENTIALS', 'An account already exists for this email. Enter your existing password to accept this invite'))
    open('/compliance-services/portal/auth/accept-invite?token=t1')
    type('Your name', 'T'); type('Choose a password', 'long-enough'); press('Create my login')
    fireEvent.click(await screen.findByRole('link', { name: 'Forgot that password?' }))
    post.mockResolvedValue({ data: null })
    type('Email address', me.email); press('Send me a link')
    await waitFor(() => expect(post).toHaveBeenLastCalledWith('/api/v1/portal/account/compliance-services/forgot-password', { email: me.email }))
  })

  it('tells the client of a project who invited them', async () => {
    get.mockResolvedValue({ data: { clientName: 'Zeta', email: me.email, contactName: 'Thandi', invitedByName: 'Pieter', existingAccount: true } })
    open('/projects/client-portal/accept-invite?token=t1')
    expect(await screen.findByText('You already have a login')).toBeTruthy()
    expect(screen.getByText(/Pieter invited/).textContent).toContain('Zeta')
  })

  it('says when a link is broken or used', async () => {
    open('/fuel/portal/auth/accept-invite')
    expect(screen.getByRole('alert').textContent).toContain('Part of the address is missing')
    cleanup()
    post.mockRejectedValue(refuse(400, 'INVITE_EXPIRED', 'This invite link has expired or has already been used'))
    open('/fuel/portal/auth/accept-invite?token=t1')
    type('Your name', 'T'); type('Choose a password', 'long-enough'); press('Create my login')
    expect((await screen.findByRole('alert')).textContent).toContain('already been used')
  })
})

describe('a new password', () => {
  it('keeps the length that the portal asks for, and signs out here too', async () => {
    usePortalAuthStore.setState({ token: 'old', user: me })
    post.mockResolvedValue({ data: null })
    open('/portal-login/supplier/reset-password?token=r1')
    type('New password', 'nine-char'); press('Change my password')
    expect(post).not.toHaveBeenCalled()
    type('New password', 'ten-chars-1'); press('Change my password')
    expect(await screen.findByText('Your password is changed')).toBeTruthy()
    expect(post).toHaveBeenCalledWith('/api/v1/portal/account/supplier/reset-password', { token: 'r1', newPassword: 'ten-chars-1' })
    expect(usePortalAuthStore.getState().token).toBeNull()
  })

  it('uses the accountant\'s own link at the accountant\'s own address, and offers a new one when it is dead', async () => {
    post.mockRejectedValue(refuse(400, 'INVALID_RESET_TOKEN', 'This reset link is invalid or has expired. Please ask for a new one.'))
    open('/accountant/portal/reset-password?token=r1')
    type('New password', 'long-enough'); press('Change my password')
    expect((await screen.findByRole('alert')).textContent).toContain('expired')
    expect(post).toHaveBeenCalledWith('/api/v1/accountant/portal/auth/reset-password', { token: 'r1', newPassword: 'long-enough' })
    expect(screen.getByRole('link', { name: 'Ask for a new link' }).getAttribute('href')).toBe(forgotPath(door('accountant')))
  })

  it('an unknown portal goes to the staff sign-in', () => {
    open('/portal-login/nowhere/forgot-password')
    expect(screen.getByText('at /login')).toBeTruthy()
  })
})

describe('the frame', () => {
  it('asks somebody who is signed out to sign in, and remembers the page', () => {
    open('/legal-practice/portal/home')
    expect(screen.getByRole('heading', { name: 'Sign in' })).toBeTruthy()
  })

  it('changes the password with a new token, and signs out without leaving anything behind', async () => {
    usePortalAuthStore.setState({ token: 'old', user: me })
    const queries = open('/legal-practice/portal/home')
    queries.setQueryData(['private'], 'x')
    press(/Thandi Mokoena/); press('Change password')
    type('Current password', 'before'); type('New password', 'long-enough')
    post.mockResolvedValue({ data: { token: 'new' } })
    fireEvent.click(screen.getAllByRole('button', { name: 'Change password' }).at(-1)!)
    await waitFor(() => expect(usePortalAuthStore.getState().token).toBe('new'))
    expect(post).toHaveBeenCalledWith('/api/v1/portal/account/legal/change-password', { currentPassword: 'before', newPassword: 'long-enough' })
    press(/Thandi Mokoena/); press('Sign out')
    expect(await screen.findByRole('heading', { name: 'Sign in' })).toBeTruthy()
    expect(usePortalAuthStore.getState().token).toBeNull()
    expect(queries.getQueryData(['private'])).toBeUndefined()
  })

  it('knows the shortest password of each portal', () => { expect(DOORS.filter(d => minimum(d) === 10).map(d => d.key)).toEqual(['payroll-employee', 'property-owner', 'supplier']) })
})
