import { describe, it, expect, vi, afterEach, beforeEach } from 'vitest'
import { render, screen, fireEvent, cleanup } from '@testing-library/react'
import { approvalNote, approverChoices, canAskForApproval } from './tasks.approval.logic'

const setDept = vi.fn(), setApprover = vi.fn(), ask = vi.fn(), sendBackMutate = vi.fn()
type A = { taskId: string; department: string | null; approverId: string | null; approverName: string | null; approvalRequestedAt: string | null }
let data: A | undefined
let waiting: { taskId: string; boardId: string; title: string; status: string; dueDate: string | null; assigneeId: string | null; requestedAt: string }[] = []
vi.mock('../../store/auth.store', () => ({ useAuthStore: (sel: (s: { user: { userId: string } }) => unknown) => sel({ user: { userId: 'me' } }) }))
vi.mock('./tasks.api', () => ({
  useTaskAssignment: () => ({ data, isLoading: false, isError: false }),
  useDepartmentOptions: () => ({ data: ['Finance', 'Legal'] }),
  useSetTaskDepartment: () => ({ mutate: setDept, isPending: false }),
  useSetTaskApprover: () => ({ mutate: setApprover, isPending: false }),
  useRequestApproval: () => ({ mutate: ask, isPending: false }),
  useReturnApproval: () => ({ mutate: sendBackMutate, isPending: false }),
  useWaitingForMe: () => ({ data: waiting, isLoading: false, isError: false }),
}))
import { TaskAssignmentPanel } from './TaskAssignmentPanel'
import { WaitingForMePanel } from './WaitingForMePanel'

const none: A = { taskId: 't1', department: null, approverId: null, approverName: null, approvalRequestedAt: null }
const withApprover: A = { ...none, approverId: 'boss', approverName: 'Bob Boss' }
const users = [{ id: 'ann', name: 'Ann' }, { id: 'boss', name: 'Bob Boss' }, { id: 'cy', name: 'Cy' }]
const panel = (over: Partial<React.ComponentProps<typeof TaskAssignmentPanel>> = {}) =>
  render(<TaskAssignmentPanel taskId="t1" assigneeId="ann" users={users} canEdit mayWork finished={false} isAdmin={false} {...over} />)

beforeEach(() => { setDept.mockReset(); setApprover.mockReset(); ask.mockReset(); sendBackMutate.mockReset(); data = none; waiting = [] })
afterEach(cleanup)

describe('approval wording', () => {
  it('says nothing without an approver', () => expect(approvalNote(none, 'me', false, false)).toBeNull())
  it('tells the approver, the assignee and an administrator what to do', () => {
    expect(approvalNote({ ...withApprover, approverId: 'me' }, 'me', false, false)).toBe('You are the approver. Mark it done when you have checked it.')
    expect(approvalNote({ ...withApprover, approverId: 'me', approvalRequestedAt: 'x' }, 'me', false, false)).toBe('Waiting for your sign-off. Mark it done to approve it.')
    expect(approvalNote(withApprover, 'me', false, false)).toBe('Only Bob Boss can mark this done. Ask for approval when it is ready.')
    expect(approvalNote({ ...withApprover, approvalRequestedAt: 'x' }, 'me', false, false)).toBe('Waiting for Bob Boss to sign off.')
    expect(approvalNote(withApprover, 'me', true, false)).toContain('As a Tasks administrator you can also finish it.')
    expect(approvalNote(withApprover, 'me', false, true)).toBe('Signed off by Bob Boss.')
    expect(approvalNote({ ...withApprover, approverName: null }, undefined, false, false)).toContain('Only the approver can')
  })
  it('offers to ask only while it makes sense', () => {
    expect(canAskForApproval(withApprover, false, true)).toBe(true)
    expect(canAskForApproval(none, false, true)).toBe(false)
    expect(canAskForApproval({ ...withApprover, approvalRequestedAt: 'x' }, false, true)).toBe(false)
    expect(canAskForApproval(withApprover, true, true)).toBe(false)
    expect(canAskForApproval(withApprover, false, false)).toBe(false)
  })
  it('never offers the assignee as approver', () => expect(approverChoices(users, 'ann').map(u => u.id)).toEqual(['boss', 'cy']))
})

describe('TaskAssignmentPanel', () => {
  it('shows nothing to people who cannot edit when neither is set', () => {
    const { container } = panel({ canEdit: false }); expect(container.innerHTML).toBe('')
  })
  it('lets a manager set the department and clear it', () => {
    panel()
    fireEvent.change(screen.getByLabelText('Department'), { target: { value: 'Finance' } }); expect(setDept.mock.calls[0][0]).toBe('Finance')
    fireEvent.change(screen.getByLabelText('Department'), { target: { value: '' } }); expect(setDept.mock.calls[1][0]).toBeNull()
  })
  it('lists everyone but the assignee as approver and sets or clears it', () => {
    panel()
    const opts = Array.from((screen.getByLabelText('Approver') as HTMLSelectElement).options).map(o => o.value)
    expect(opts).toEqual(['', 'boss', 'cy'])
    fireEvent.change(screen.getByLabelText('Approver'), { target: { value: 'boss' } }); expect(setApprover.mock.calls[0][0]).toBe('boss')
    fireEvent.change(screen.getByLabelText('Approver'), { target: { value: '' } }); expect(setApprover.mock.calls[1][0]).toBeNull()
  })
  it('shows read-only people what is set, without controls', () => {
    data = { ...withApprover, department: 'Finance' }
    panel({ canEdit: false })
    expect(screen.queryByLabelText('Approver')).toBeNull(); expect(screen.queryByLabelText('Department')).toBeNull()
    expect(screen.getByText('Finance')).toBeTruthy(); expect(screen.getByText('Bob Boss')).toBeTruthy()
    expect(screen.getByRole('status').textContent).toContain('Only Bob Boss can mark this done')
  })
  it('the person working on it can ask for sign-off once, and a read-only person cannot', () => {
    data = withApprover
    panel({ canEdit: false })
    fireEvent.click(screen.getByText('Ask Bob Boss to sign off')); expect(ask).toHaveBeenCalledTimes(1)
    cleanup(); panel({ canEdit: false, mayWork: false }); expect(screen.queryByText('Ask Bob Boss to sign off')).toBeNull()
    cleanup(); data = { ...withApprover, approvalRequestedAt: '2026-12-23T10:00:00Z' }; panel({ canEdit: false }); expect(screen.queryByText('Ask Bob Boss to sign off')).toBeNull()
  })
  it('a finished task has no controls and says it was signed off', () => {
    data = { ...withApprover, department: 'Finance' }
    panel({ finished: true })
    expect(screen.queryByLabelText('Approver')).toBeNull(); expect(screen.queryByLabelText('Department')).toBeNull()
    expect(screen.getByRole('status').textContent).toBe('Signed off by Bob Boss.')
  })
  it('keeps a department HR no longer lists so it is not silently lost', () => {
    data = { ...none, department: 'Old Dept' }
    panel()
    expect(Array.from((screen.getByLabelText('Department') as HTMLSelectElement).options).map(o => o.value)).toEqual(['', 'Old Dept', 'Finance', 'Legal'])
  })
})

describe('WaitingForMePanel', () => {
  it('is silent with nothing waiting', () => { const { container } = render(<WaitingForMePanel onOpenTask={() => {}} />); expect(container.innerHTML).toBe('') })
  it('lists the tasks and opens one', () => {
    waiting = [{ taskId: 't1', boardId: 'b1', title: 'Sign the lease', status: 'IN_REVIEW', dueDate: null, assigneeId: 'ann', requestedAt: '2026-12-23T10:00:00Z' }]
    const open = vi.fn(); render(<WaitingForMePanel onOpenTask={open} />)
    expect(screen.getByText('Waiting for your sign-off (1)')).toBeTruthy()
    fireEvent.click(screen.getByText('Sign the lease')); expect(open).toHaveBeenCalledWith({ boardId: 'b1', id: 't1' })
  })
})
