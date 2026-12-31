// @vitest-environment jsdom
import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest'
import { render, screen, fireEvent, waitFor, cleanup } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'

const api = vi.hoisted(() => ({ employments: vi.fn(), payslips: vi.fn(), payslipPdf: vi.fn(), certificates: vi.fn(), certificatePdf: vi.fn(), balances: vi.fn(), requests: vi.fn(), ask: vi.fn() }))
vi.mock('../../api/employeePortal.api', () => ({ employeePortalApi: api }))
const staff = vi.hoisted(() => ({ post: vi.fn() }))
vi.mock('../../api/client', () => ({ apiClient: staff }))
import { EmployeePortalPage } from './EmployeePortalPage'
import { PortalInviteDialog } from '../hr/PortalInviteDialog'

const job = (n: number, company: string) => ({ employeeId: `e${n}`, company, fullName: 'Thandi Mokoena', employeeNumber: `EMP-${n}`, jobTitle: 'Operator' })
const wrap = (ui: React.ReactNode) => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><MemoryRouter initialEntries={['/hr-portal']}>{ui}</MemoryRouter></QueryClientProvider>)

beforeEach(() => {
  vi.resetAllMocks()
  api.employments.mockResolvedValue([job(1, 'Zeta Plant Hire')])
  api.payslips.mockResolvedValue([{ id: 'p1', payRunNumber: 'PAY-1', totalEarnings: 18500, totalDeductions: 3120.55, netPay: 15379.45, taxYear: 2027 }])
  api.balances.mockResolvedValue([{ id: 'b', leaveType: 'ANNUAL', entitledDays: 15, takenDays: 4, pendingDays: 1, availableDays: 10 }])
  api.requests.mockResolvedValue([{ id: 'r', leaveType: 'ANNUAL', startDate: '2027-01-11', endDate: '2027-01-11', daysRequested: 1, reason: null, status: 'REJECTED', rejectionReason: 'Too few operators that week' }])
})
afterEach(cleanup)

describe('the employee portal', () => {
  it('shows the payslips and downloads one', async () => {
    wrap(<EmployeePortalPage />)
    expect(await screen.findByText('PAY-1')).toBeTruthy()
    expect(screen.queryByLabelText('Company')).toBeNull()
    fireEvent.click(screen.getByRole('button', { name: 'Payslip PAY-1' }))
    await waitFor(() => expect(api.payslipPdf).toHaveBeenCalledWith('e1', expect.objectContaining({ id: 'p1' })))
  })

  it('asks for leave, half a day on one date, and shows why a request was refused', async () => {
    wrap(<EmployeePortalPage />)
    fireEvent.click(await screen.findByRole('button', { name: 'Leave' }))
    expect(await screen.findByText('10 days')).toBeTruthy()
    expect(await screen.findByText('Too few operators that week')).toBeTruthy()
    fireEvent.click(screen.getByRole('button', { name: 'Ask for leave' }))
    fireEvent.click(screen.getByRole('button', { name: 'Send request' }))
    expect(screen.getByText('Choose the first day.')).toBeTruthy()
    expect(api.ask).not.toHaveBeenCalled()
    fireEvent.change(screen.getByLabelText('First day'), { target: { value: '2027-02-08' } })
    fireEvent.click(screen.getByLabelText('Only half of that day'))
    api.ask.mockRejectedValueOnce({ response: { status: 400, data: { message: 'You already have leave on that day' } } })
    fireEvent.click(screen.getByRole('button', { name: 'Send request' }))
    expect((await screen.findByRole('alert')).textContent).toBe('You already have leave on that day')
    api.ask.mockResolvedValueOnce({})
    fireEvent.click(screen.getByRole('button', { name: 'Send request' }))
    await waitFor(() => expect(screen.queryByRole('dialog')).toBeNull())
    expect(api.ask).toHaveBeenLastCalledWith('e1', { leaveType: 'ANNUAL', startDate: '2027-02-08', endDate: '2027-02-08', reason: null, halfDay: true, medicalCertificate: false })
  })

  it('lets someone with two employers choose, and never mixes them', async () => {
    api.employments.mockResolvedValue([job(1, 'Zeta Plant Hire'), job(2, 'Yellow Diggers')])
    wrap(<EmployeePortalPage />)
    fireEvent.change(await screen.findByLabelText('Company'), { target: { value: 'e2' } })
    await waitFor(() => expect(api.payslips).toHaveBeenLastCalledWith('e2'))
  })

  it('says so when there is nothing, and when it failed', async () => {
    api.employments.mockResolvedValue([])
    wrap(<EmployeePortalPage />)
    expect(await screen.findByText('Nothing to show yet')).toBeTruthy()
    cleanup()
    api.employments.mockRejectedValue({ response: { status: 500 } })
    wrap(<EmployeePortalPage />)
    expect(await screen.findByText('Your details could not be loaded')).toBeTruthy()
  })
})

describe('inviting an employee', () => {
  it('sends it to the address that HR sees and can change', async () => {
    const close = vi.fn()
    staff.post.mockResolvedValue({})
    wrap(<PortalInviteDialog employee={{ id: 'e1', fullName: 'Thandi Mokoena', email: 'work@zeta.co.za' }} onClose={close} />)
    fireEvent.change(screen.getByLabelText('Send it to'), { target: { value: 'thandi@example.com' } })
    fireEvent.click(screen.getByRole('button', { name: 'Send invitation' }))
    await waitFor(() => expect(close).toHaveBeenCalled())
    expect(staff.post).toHaveBeenCalledWith('/api/v1/hr/employees/e1/portal-invite', { inviteEmail: 'thandi@example.com' })
  })
})
