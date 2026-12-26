import { afterEach, beforeEach, describe, it, expect, vi } from 'vitest'
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { readFileSync } from 'node:fs'
import * as sample from './account.fixtures'

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), patch: vi.fn(), put: vi.fn() }))
vi.mock('../../api/client', () => ({ apiClient: api }))
vi.mock('qrcode', () => ({ default: { toDataURL: async () => 'data:image/png;base64,x' } }))
import { useAuthStore } from '../../store/auth.store'
import { AcceptInvitePage } from './AcceptInvitePage'
import { ForgotPasswordPage } from './ForgotPasswordPage'
import { LoginPage } from './LoginPage'
import { VerifyEmailPage } from './VerifyEmailPage'
import { LegalPage } from '../legal/LegalPage'

const show = (at: string) => render(
  <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><MemoryRouter initialEntries={[at]}><Routes>
    <Route path="/login" element={<LoginPage />} /><Route path="/invite/accept" element={<AcceptInvitePage />} /><Route path="/forgot-password" element={<ForgotPasswordPage />} /><Route path="/verify-email" element={<VerifyEmailPage />} />
    <Route path="/terms" element={<LegalPage type="TERMS" />} /><Route path="/dashboard" element={<p>The dashboard</p>} />
  </Routes></MemoryRouter></QueryClientProvider>)
const type = (label: RegExp, value: string) => fireEvent.change(screen.getByLabelText(label, { selector: 'input' }), { target: { value } })
const press = (name: RegExp) => fireEvent.click(screen.getByRole('button', { name }))
const signIn = () => { type(/Email/, 'thandi@zeta.co.za'); type(/^Password/, 'long enough'); press(/^Sign in/) }
const answer = (next: string, more = {}) => ({ data: { next, session: null, challengeId: null, companies: [], ...more } })
const refuse = (errorCode: string, message: string, status = 422) => ({ response: { status, data: { errorCode, message } } })

beforeEach(() => { api.get.mockReset(); api.post.mockReset(); useAuthStore.getState().logout() })
afterEach(cleanup)

describe('signing in', () => {
  it('needs an address and a password, not a company (M1)', async () => {
    api.post.mockResolvedValue(answer('SIGNED_IN', { session: sample.session }))
    show('/login'); expect(screen.queryByLabelText(/company/i)).toBeNull(); signIn()
    expect(await screen.findByText('The dashboard')).toBeTruthy()
    expect(api.post.mock.calls[0]).toEqual(['/api/v1/auth/sessions', { email: 'thandi@zeta.co.za', password: 'long enough', companySlug: undefined }])
    expect(useAuthStore.getState().user?.email).toBe('thandi@zeta.co.za')
  })

  it('asks which company only when there is more than one', async () => {
    api.post.mockResolvedValueOnce(answer('CHOOSE_COMPANY', { companies: [{ slug: 'alpha', name: 'Alpha' }, { slug: 'zeta', name: 'Zeta Fuels' }] })).mockResolvedValueOnce(answer('SIGNED_IN', { session: sample.session }))
    show('/login'); signIn()
    fireEvent.click(await screen.findByRole('button', { name: 'Zeta Fuels' }))
    expect(await screen.findByText('The dashboard')).toBeTruthy()
    expect(api.post.mock.calls[1][1].companySlug).toBe('zeta')
  })

  it('asks for the code, says when it is wrong, and takes a recovery code', async () => {
    api.post.mockResolvedValueOnce(answer('MFA_REQUIRED', { challengeId: 'c1' })).mockRejectedValueOnce(refuse('MFA_CODE_WRONG', 'That code is not right.')).mockResolvedValueOnce({ data: sample.session })
    show('/login'); signIn()
    const title = await screen.findByRole('heading', { name: 'Enter your code' })
    expect(document.activeElement).toBe(title)
    type(/Six-digit/, '123456'); press(/^Sign in/)
    expect(await screen.findByText('That code is not right.')).toBeTruthy()
    press(/do not have my phone/); type(/Recovery code/, 'K7QMX-4RTPA'); press(/^Sign in/)
    expect(await screen.findByText('The dashboard')).toBeTruthy()
    expect(api.post.mock.calls[2]).toEqual(['/api/v1/auth/sessions/mfa', { challengeId: 'c1', code: 'K7QMX-4RTPA' }])
  })

  it('goes back to the password when it took too long', async () => {
    api.post.mockResolvedValueOnce(answer('MFA_REQUIRED', { challengeId: 'c1' })).mockRejectedValueOnce(refuse('MFA_START_AGAIN', 'x', 410))
    show('/login'); signIn(); await screen.findByRole('heading', { name: 'Enter your code' }); type(/Six-digit/, '123456'); press(/^Sign in/)
    expect(await screen.findByText(/took too long/)).toBeTruthy()
    expect((screen.getByLabelText(/^Password/, { selector: 'input' }) as HTMLInputElement).value).toBe('')
  })

  it('sets up the app when the role needs it, and shows the recovery codes before anything else', async () => {
    api.post.mockResolvedValueOnce(answer('MFA_SETUP_REQUIRED', { challengeId: 'c2' })).mockResolvedValueOnce({ data: { secret: 'ABCDEFGH', uri: 'otpauth://totp/x' } }).mockResolvedValueOnce({ data: { session: sample.session, recoveryCodes: sample.codes } })
    show('/login'); signIn()
    await screen.findByText(/a password alone is no longer enough/); press(/Set it up/)
    expect(await screen.findByText('ABCD EFGH')).toBeTruthy()
    type(/Six-digit/, '654321'); press(/Turn on/)
    expect(await screen.findAllByText(/-4RTPA$/)).toHaveLength(10)
    expect(useAuthStore.getState().isAuthenticated).toBe(false)
    expect((screen.getByRole('button', { name: 'Continue' }) as HTMLButtonElement).disabled).toBe(true)
    fireEvent.click(screen.getByRole('checkbox')); press(/Continue/)
    expect(await screen.findByText('The dashboard')).toBeTruthy()
  })
})

describe('an invitation', () => {
  const invited = (more = {}) => api.get.mockImplementation((url: string) => Promise.resolve({ data: url.includes('legal') ? sample.options.documents : { firstName: 'Sipho', lastName: 'D', email: 'sipho@x.co.za', roleName: 'EMPLOYEE', ...more } }))

  it('is open to someone who is not signed in', () => {
    const app = readFileSync('src/App.tsx', 'utf8')
    expect(app.indexOf('path="/invite/accept"')).toBeGreaterThan(0)
    expect(app.indexOf('path="/invite/accept"')).toBeLessThan(app.indexOf('<ProtectedRoute><AppShell />'))
  })

  it('sets one password for a new person', async () => {
    invited(); api.post.mockResolvedValue({ data: sample.session })
    show('/invite/accept?token=abc'); await screen.findByRole('heading', { name: 'Welcome, Sipho' })
    type(/Choose a password/, 'long enough'); press(/Create my account/)
    expect(await screen.findByText(/You need to accept both/)).toBeTruthy(); expect(api.post).not.toHaveBeenCalled()
    fireEvent.click(screen.getByRole('checkbox')); press(/Create my account/)
    await screen.findByText('The dashboard')
    expect(api.post.mock.calls[0][1]).toEqual({ token: 'abc', password: 'long enough', existingAccount: false, acceptedDocuments: ['d-terms', 'd-privacy'] })
  })

  it('lets someone who has an account keep their password', async () => {
    invited({ hasAccount: true }); api.post.mockResolvedValue({ data: sample.session })
    show('/invite/accept?token=abc'); await screen.findByRole('heading', { name: 'Accept with your existing account' })
    type(/Your HandyFlow password/, 'long enough'); fireEvent.click(screen.getByRole('checkbox')); press(/Accept and sign in/)
    await screen.findByText('The dashboard')
    expect(api.post.mock.calls[0][1].existingAccount).toBe(true)
  })

  it('says why a link does not work', async () => {
    api.get.mockRejectedValue(refuse('BAD_REQUEST', 'This invitation link has expired.', 400))
    show('/invite/accept?token=abc'); expect(await screen.findByText('This invitation link has expired.')).toBeTruthy()
    cleanup(); show('/invite/accept'); expect(screen.getByText(/Part of the address is missing/)).toBeTruthy()
  })
})

describe('the other pages', () => {
  it('resets a password with the address alone, and does not tell whether it is known', async () => {
    api.post.mockResolvedValue({ data: null })
    show('/forgot-password'); type(/Email/, 'a@b.co.za'); press(/Send me a link/)
    expect(await screen.findByText(/is known to us/)).toBeTruthy(); expect(api.post.mock.calls[0][1]).toEqual({ email: 'a@b.co.za' })
  })
  it('confirms an address once', async () => {
    api.post.mockResolvedValue({ data: null })
    show('/verify-email?token=t'); expect(await screen.findByText(/Your address is confirmed/)).toBeTruthy(); expect(api.post).toHaveBeenCalledTimes(1)
  })
  it('shows the current terms with their version, and says so when they are not final', async () => {
    api.get.mockResolvedValue({ data: sample.options.documents })
    show('/terms'); expect(await screen.findByText('This document is not final.')).toBeTruthy(); expect(screen.queryByText(/Version/)).toBeNull(); cleanup()
    api.get.mockResolvedValue({ data: [{ ...sample.options.documents[0], version: 2, placeholder: false, body: '# Payment\n\nYou pay monthly.' }] })
    show('/terms'); expect(await screen.findByRole('heading', { name: 'Payment' })).toBeTruthy(); expect(screen.getByText(/Version 2, published 26 December 2026/)).toBeTruthy()
    await waitFor(() => expect(screen.queryByText(/Loading/)).toBeNull())
  })
})
