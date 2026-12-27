// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { act, cleanup, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { SupportBanner } from '../../components/shell/SupportBanner'
import { useAuthStore } from '../../store/auth.store'
import { beginSupportView, endSupportView, isSupportTab, supportTabStarts, useSupportView, type SupportView } from '../../store/supportView'
import { SupportViewPage } from './SupportViewPage'
import { codeIn, hiddenWords, left } from './supportView.logic'

const post = vi.hoisted(() => vi.fn())
vi.mock('../../api/client', () => ({ apiClient: { post } }))

const CODE = 'c'.repeat(43)
const view = (o: Partial<SupportView> = {}): SupportView => ({ token: 't1', session: 's', tenantId: 'x', company: 'Fast Print', staff: 'sam@handyflow.co.za', until: new Date(Date.now() + 1_800_000).toISOString(), modules: ['crm', 'core'], hidden: ['HEALTH', 'PAYROLL', 'IDENTITY'], permissions: ['CUSTOMER_READ'], ...o })
const mine = { userId: 'me', tenantId: 'mine', email: 'me@example.com', firstName: 'My', lastName: 'Self', permissions: [] }

beforeEach(() => { useAuthStore.persist.setOptions({ storage: { getItem: () => null, setItem: () => {}, removeItem: () => {} } }); useSupportView.setState({ view: null, over: null }); sessionStorage.clear(); localStorage.clear() })
afterEach(() => { cleanup(); post.mockReset(); window.history.replaceState(null, '', '/') })
const open = (hash: string) => { window.history.replaceState(null, '', `/support-view${hash}`); render(<MemoryRouter><SupportViewPage /></MemoryRouter>) }

describe('the rules', () => {
  it('reads the code only when it looks like one', () => { expect(codeIn(`#${CODE}`)).toBe(CODE); expect(codeIn('#x')).toBeNull(); expect(codeIn('')).toBeNull() })
  it('counts down and stops', () => { expect(left('2026-12-27T10:00:00Z', Date.parse('2026-12-27T09:47:55Z'))).toBe('12:05'); expect(left('2026-12-27T10:00:00Z', Date.parse('2026-12-27T10:00:00Z'))).toBeNull() })
  it('names what is hidden', () => expect(hiddenWords(['HEALTH', 'PAYROLL', 'IDENTITY'])).toBe('health records, pay and identity and bank numbers'))
})

describe('opening', () => {
  it('swaps the code once, takes it out of the address and shows only the parts of the session', async () => {
    post.mockResolvedValue({ data: view() }); open(`#${CODE}`)
    expect(await screen.findByRole('heading', { name: 'Fast Print' })).toBeTruthy()
    expect(post).toHaveBeenCalledTimes(1); expect(window.location.hash).toBe('')
    expect(screen.getAllByRole('link').map(a => a.getAttribute('href'))).toEqual(['/customers', '/settings'])
    expect(useAuthStore.getState().token).toBe('t1')
  })
  it('says that a used link is closed', async () => {
    post.mockRejectedValue({ isAxiosError: true, response: { status: 401, data: { message: 'This link has been used or is too old.' } } }); open(`#${'d'.repeat(43)}`)
    expect((await screen.findByRole('alert')).textContent).toMatch(/used or is too old/)
  })
  it('without a code there is nothing to open', () => { open(''); expect(screen.getByText(/closes when the page is loaded again/)).toBeTruthy(); expect(post).not.toHaveBeenCalled() })
})

describe('the other sign-in of this browser', () => {
  it('is not overwritten, not ended and not used', () => {
    localStorage.setItem('handyflow-auth', JSON.stringify({ state: { user: mine }, version: 1 }))
    const before = localStorage.getItem('handyflow-auth'), ask = vi.spyOn(globalThis, 'fetch')
    beginSupportView(view()); useAuthStore.getState().logout()
    expect(localStorage.getItem('handyflow-auth')).toBe(before); expect(ask).not.toHaveBeenCalled()
    expect(useAuthStore.getState().user).toBeNull(); expect(useSupportView.getState().over).toMatch(/closed/); expect(isSupportTab()).toBe(true)
    ask.mockRestore()
  })
  it('does not show up in the tab after a reload', () => {
    beginSupportView(view()); const replace = vi.fn()
    expect(supportTabStarts({ pathname: '/customers', replace })).toBe(true); expect(replace).toHaveBeenCalledWith('/support-view')
    sessionStorage.clear(); expect(supportTabStarts({ pathname: '/customers', replace })).toBe(false)
  })
})

describe('the banner', () => {
  it('names the company and the person, and ends the session on the server', async () => {
    post.mockResolvedValue({}); beginSupportView(view()); render(<SupportBanner view={view()} />)
    expect(screen.getByRole('region', { name: 'Support session' }).textContent).toMatch(/Fast Print.*sam@handyflow.co.za/)
    await userEvent.click(screen.getByRole('button', { name: 'End session' }))
    expect(post).toHaveBeenCalledWith('/api/v1/auth/support-view/end', { token: 't1' }); expect(useAuthStore.getState().token).toBeNull()
  })
  it('closes the page when the time is over', async () => {
    const v = view({ until: new Date(Date.now() - 1000).toISOString() })
    act(() => beginSupportView(v)); render(<SupportBanner view={v} />)
    await waitFor(() => expect(useSupportView.getState().over).toMatch(/time/)); endSupportView('again')
  })
})
