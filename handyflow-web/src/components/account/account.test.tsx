import { afterEach, beforeEach, describe, it, expect, vi } from 'vitest'
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import type { ReactNode } from 'react'
import * as sample from '../../pages/auth/account.fixtures'

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), patch: vi.fn(), put: vi.fn() }))
vi.mock('../../api/client', () => ({ apiClient: api }))
vi.mock('qrcode', () => ({ default: { toDataURL: async () => 'data:image/png;base64,x' } }))
import { useAuthStore } from '../../store/auth.store'
import { PeopleImportPage } from '../../pages/settings/PeopleImportPage'
import { AccountNotices } from './AccountNotices'
import { ConsentCard } from './ConsentCard'
import { SetupChecklist } from './SetupChecklist'
import { TwoStepCard } from './TwoStepCard'

const show = (what: ReactNode) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><MemoryRouter>{what}</MemoryRouter></QueryClientProvider>)
const press = (name: RegExp | string) => fireEvent.click(screen.getByRole('button', { name }))
const type = (label: RegExp, value: string) => fireEvent.change(screen.getByLabelText(label, { selector: 'input' }), { target: { value } })

beforeEach(() => { for (const f of Object.values(api)) f.mockReset(); useAuthStore.getState().setAuth('t', { ...sample.session }) })
afterEach(cleanup)

describe('AccountNotices', () => {
  it('says nothing when nothing waits, or when it cannot be read', async () => {
    api.get.mockResolvedValue({ data: sample.calm }); const { container } = show(<AccountNotices />)
    await waitFor(() => expect(container.querySelector('.hf-notices')).toBeTruthy()); expect(container.textContent).toBe('')
    cleanup(); api.get.mockRejectedValue(new Error('down')); expect(show(<AccountNotices />).container.textContent).toBe('')
  })
  it('sends a new link and gives the day for two-step sign-in', async () => {
    api.get.mockResolvedValue({ data: sample.newOwner }); api.post.mockResolvedValue({ data: null }); show(<AccountNotices />)
    expect(await screen.findByText(/from 10 January 2027/)).toBeTruthy()
    press('Send a new link'); expect(await screen.findByText(/We sent you a new link/)).toBeTruthy()
  })
  it('gives an older company its day, and asks for a new version of the documents', async () => {
    api.get.mockResolvedValue({ data: { ...sample.newOwner, emailCheckFrom: '2099-01-09T08:00:00Z', documents: [{ ...sample.options.documents[0], placeholder: false, version: 1 }] } }); api.post.mockResolvedValue({ data: [] })
    show(<AccountNotices />); expect(await screen.findByText(/before 9 January 2099/)).toBeTruthy()
    press('I accept'); await waitFor(() => expect(api.post).toHaveBeenCalledWith('/api/v1/legal/acceptances', { documentIds: ['d-terms'] }))
  })
})

describe('SetupChecklist', () => {
  it('shows a few steps with who can do them, and skips one', async () => {
    const list = sample.checklists['51-250']
    api.get.mockResolvedValue({ data: list }); api.patch.mockResolvedValue({ data: { ...list, done: 1, items: list.items.map(i => i.key === 'BRANCHES' ? { ...i, state: 'SKIPPED' } : i) } })
    show(<SetupChecklist />); expect(await screen.findByText('0 of 10 done')).toBeTruthy(); expect(screen.getAllByRole('listitem')).toHaveLength(5)
    expect(screen.queryByRole('button', { name: /Skip: Confirm your email/ })).toBeNull()
    press('Show all 10 steps'); expect(screen.getByText(/Someone with more rights/)).toBeTruthy()
    press(/Skip: Add your branches/); expect(await screen.findByRole('button', { name: /Put back: Add your branches/ })).toBeTruthy()
    expect(api.patch).toHaveBeenCalledWith('/api/v1/onboarding/checklist', { item: 'BRANCHES', state: 'SKIPPED' })
  })
  it('is gone when all is done, for a company without one, and for someone without the right', async () => {
    api.get.mockResolvedValue({ data: { sizeBand: null, items: [], done: 0, total: 0 } }); const { container } = show(<SetupChecklist />)
    await waitFor(() => expect(api.get).toHaveBeenCalled()); expect(container.textContent).toBe(''); cleanup()
    api.get.mockClear(); useAuthStore.getState().setAuth('t', { ...sample.session, permissions: [] }); show(<SetupChecklist />); expect(api.get).not.toHaveBeenCalled()
  })
})

describe('TwoStepCard', () => {
  it('asks for the password, then the code, then shows the recovery codes', async () => {
    api.get.mockResolvedValue({ data: sample.newOwner }); api.post.mockResolvedValueOnce({ data: { secret: 'ABCDEFGH', uri: 'otpauth://x' } }).mockResolvedValueOnce({ data: sample.codes })
    show(<TwoStepCard />); fireEvent.click(await screen.findByRole('button', { name: 'Turn on two-step sign-in' })); type(/Your password/, 'pw'); press('Continue')
    await screen.findByText('ABCD EFGH'); type(/Six-digit/, '123456'); press('Turn on')
    expect(await screen.findAllByText(/-4RTPA$/)).toHaveLength(10); expect(api.post.mock.calls[0][1]).toEqual({ password: 'pw', code: undefined })
  })
  it('offers no way to turn it off when the role needs it', async () => {
    api.get.mockResolvedValue({ data: sample.calm }); show(<TwoStepCard />); await screen.findByRole('button', { name: 'New recovery codes' }); expect(screen.queryByRole('button', { name: 'Turn off' })).toBeNull(); cleanup()
    api.get.mockResolvedValue({ data: { ...sample.calm, twoStep: { ...sample.calm.twoStep, required: false } } }); show(<TwoStepCard />); expect(await screen.findByRole('button', { name: 'Turn off' })).toBeTruthy()
  })
})

it('ConsentCard takes consent back with one click', async () => {
  const rows = [{ channel: 'SMS', wording: 'By SMS.', granted: true, since: null }]
  api.get.mockResolvedValue({ data: rows }); api.put.mockResolvedValue({ data: [{ ...rows[0], granted: false }] }); show(<ConsentCard />)
  fireEvent.click(await screen.findByLabelText('By SMS.')); expect(await screen.findByText('Saved')).toBeTruthy(); expect(api.put.mock.calls[0][1]).toEqual({ SMS: false })
})

describe('PeopleImportPage', () => {
  const choose = async () => { api.get.mockImplementation((u: string) => Promise.resolve({ data: u.endsWith('/imports') ? { mostRows: 1000, imports: [] } : sample.checked })); show(<PeopleImportPage />); await screen.findByText(/1.000 people in one file/); fireEvent.change(screen.getByTestId('people-file'), { target: { files: [new File(['x'], 'people.csv')] } }) }
  it('shows what is wrong first, and invites only after a second click', async () => {
    api.post.mockResolvedValueOnce({ data: sample.checked }).mockResolvedValueOnce({ data: { ...sample.checked, status: 'RUNNING', ready: 955, invited: 25 } })
    await choose(); expect(await screen.findByText(/980 people can be invited. 20 lines have a problem/)).toBeTruthy(); expect(screen.getAllByRole('row')).toHaveLength(21); expect(api.post).toHaveBeenCalledTimes(1)
    press('Invite 980 people'); expect(await screen.findByText(/25 of 980 invited/)).toBeTruthy(); expect(api.post.mock.calls[1][0]).toBe('/api/v1/people/imports/j1/start')
  })
  it('does not start when the plan has no room', async () => {
    api.post.mockResolvedValueOnce({ data: { ...sample.checked, seatsLeft: 4 } }); await choose()
    expect(await screen.findByText(/room for 4 more people/)).toBeTruthy(); expect((screen.getByRole('button', { name: /Invite/ }) as HTMLButtonElement).disabled).toBe(true)
  })
  it('says why a file cannot be used', async () => {
    api.post.mockRejectedValueOnce({ response: { status: 422, data: { message: 'This is not a CSV file.' } } }); await choose(); expect(await screen.findByText('This is not a CSV file.')).toBeTruthy()
  })
})
