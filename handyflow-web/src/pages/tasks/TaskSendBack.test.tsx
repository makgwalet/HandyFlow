import { describe, it, expect, vi, afterEach, beforeEach } from 'vitest'
import { render, screen, fireEvent, cleanup } from '@testing-library/react'
import { readFileSync } from 'node:fs'
import { canSendBack, sendBackProblem } from './tasks.approval.logic'

const sendBackMutate = vi.fn()
type A = { taskId: string; department: string | null; approverId: string | null; approverName: string | null; approvalRequestedAt: string | null }
let data: A
let myId = 'boss'
vi.mock('../../store/auth.store', () => ({ useAuthStore: (sel: (s: { user: { userId: string } }) => unknown) => sel({ user: { userId: myId } }) }))
vi.mock('./tasks.api', async importOriginal => ({
  ...(await importOriginal<typeof import('./tasks.api')>()),
  useTaskAssignment: () => ({ data, isLoading: false, isError: false }),
  useDepartmentOptions: () => ({ data: [] }),
  useSetTaskDepartment: () => ({ mutate: vi.fn(), isPending: false }),
  useSetTaskApprover: () => ({ mutate: vi.fn(), isPending: false }),
  useRequestApproval: () => ({ mutate: vi.fn(), isPending: false }),
  useReturnApproval: () => ({ mutate: sendBackMutate, isPending: false }),
}))
import { TaskAssignmentPanel } from './TaskAssignmentPanel'

const waiting: A = { taskId: 't1', department: null, approverId: 'boss', approverName: 'Bob Boss', approvalRequestedAt: '2026-12-23T10:00:00Z' }
const panel = (over: Partial<React.ComponentProps<typeof TaskAssignmentPanel>> = {}) =>
  render(<TaskAssignmentPanel taskId="t1" assigneeId="ann" users={[]} canEdit={false} mayWork finished={false} isAdmin={false} {...over} />)
beforeEach(() => { sendBackMutate.mockReset(); data = waiting; myId = 'boss' })
afterEach(cleanup)

describe('send back rules', () => {
  it('is for the approver or an administrator, while a request waits and the task is open', () => {
    expect(canSendBack(waiting, 'boss', false, false)).toBe(true)
    expect(canSendBack(waiting, 'me', true, false)).toBe(true)
    expect(canSendBack(waiting, 'me', false, false)).toBe(false)
    expect(canSendBack(waiting, undefined, false, false)).toBe(false)
    expect(canSendBack({ ...waiting, approvalRequestedAt: null }, 'boss', true, false)).toBe(false)
    expect(canSendBack({ ...waiting, approverId: null }, 'boss', true, false)).toBe(false)
    expect(canSendBack(waiting, 'boss', true, true)).toBe(false)
  })
  it('wants a comment of 5 to 2000 characters, not counting spaces around it', () => {
    expect(sendBackProblem('')).toMatch(/at least 5/); expect(sendBackProblem(' abcd ')).toMatch(/at least 5/); expect(sendBackProblem('abcde')).toBeNull()
    expect(sendBackProblem('  abcde  ')).toBeNull(); expect(sendBackProblem('x'.repeat(2000))).toBeNull()
    expect(sendBackProblem('x'.repeat(2001))).toMatch(/at most 2000/); expect(sendBackProblem(' ' + 'x'.repeat(2000) + ' ')).toBeNull()
  })
})

describe('Send back on the task', () => {
  it('shows only to the approver while a request waits', () => {
    panel(); expect(screen.getByText('Send back with comments')).toBeTruthy()
    cleanup(); myId = 'someone'; panel(); expect(screen.queryByText('Send back with comments')).toBeNull()
    cleanup(); panel({ isAdmin: true }); expect(screen.getByText('Send back with comments')).toBeTruthy()
    cleanup(); myId = 'boss'; data = { ...waiting, approvalRequestedAt: null }; panel(); expect(screen.queryByText('Send back with comments')).toBeNull()
    cleanup(); data = waiting; panel({ finished: true }); expect(screen.queryByText('Send back with comments')).toBeNull()
  })
  it('opens a comment box, keeps the button off until the comment is long enough, and sends it trimmed', () => {
    panel()
    expect(screen.queryByLabelText('What needs to change')).toBeNull()
    fireEvent.click(screen.getByText('Send back with comments'))
    expect(screen.queryByText('Send back with comments')).toBeNull() // the button gives way to the box
    const go = screen.getByRole('button', { name: 'Send back' }) as HTMLButtonElement
    expect(go.disabled).toBe(true); expect(go.title).toMatch(/at least 5/)
    expect((screen.getByLabelText('What needs to change') as HTMLTextAreaElement).maxLength).toBe(2000)
    fireEvent.change(screen.getByLabelText('What needs to change'), { target: { value: '  Add the totals  ' } })
    expect(go.disabled).toBe(false); expect(go.title).toBe('')
    fireEvent.click(go)
    expect(sendBackMutate).toHaveBeenCalledTimes(1)
    expect(sendBackMutate.mock.calls[0][0]).toBe('Add the totals')
    // success closes and clears the box
    sendBackMutate.mock.calls[0][1].onSuccess()
  })
  it('closes and clears the box when it succeeds, and on Cancel', async () => {
    panel()
    fireEvent.click(screen.getByText('Send back with comments'))
    fireEvent.change(screen.getByLabelText('What needs to change'), { target: { value: 'Add the totals' } })
    fireEvent.click(screen.getByRole('button', { name: 'Send back' }))
    const { act } = await import('@testing-library/react')
    act(() => { sendBackMutate.mock.calls[0][1].onSuccess() })
    expect(screen.queryByLabelText('What needs to change')).toBeNull()
    fireEvent.click(screen.getByText('Send back with comments'))
    expect((screen.getByLabelText('What needs to change') as HTMLTextAreaElement).value).toBe('') // cleared
    fireEvent.change(screen.getByLabelText('What needs to change'), { target: { value: 'half written' } })
    fireEvent.click(screen.getByText('Cancel'))
    expect(screen.queryByLabelText('What needs to change')).toBeNull()
    expect(sendBackMutate).toHaveBeenCalledTimes(1)
    fireEvent.click(screen.getByText('Send back with comments'))
    expect((screen.getByLabelText('What needs to change') as HTMLTextAreaElement).value).toBe('')
  })
})

describe('wiring', () => {
  it('the panel uses the hook, and the hook uses the server endpoint', () => {
    expect(readFileSync('src/pages/tasks/TaskAssignmentPanel.tsx', 'utf8')).toContain("sendBack.mutate(backText.trim(), { onSuccess: () => { setBackOpen(false); setBackText('') } })")
    expect(readFileSync('src/pages/tasks/tasks.api.ts', 'utf8')).toContain('/api/v1/tasks/${taskId}/return-approval')
  })
})
