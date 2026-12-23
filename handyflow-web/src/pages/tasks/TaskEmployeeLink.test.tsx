import { describe, it, expect, vi, afterEach, beforeEach } from 'vitest'
import { render, screen, fireEvent, cleanup } from '@testing-library/react'

const mutate = vi.fn()
let link: { taskId: string; employeeId: string | null; employeeName: string | null } | undefined
vi.mock('./tasks.api', () => ({
  useTaskEmployee: () => ({ data: link, isLoading: false, isError: false }),
  useEmployeeOptions: () => ({ data: [{ id: 'e1', name: 'Thandi Dlamini', jobTitle: 'Driver' }] }),
  useSetTaskEmployee: () => ({ mutate, isPending: false }),
}))
import { TaskEmployeeLink } from './TaskEmployeeLink'

describe('TaskEmployeeLink', () => {
  beforeEach(() => { mutate.mockReset(); link = { taskId: 't1', employeeId: null, employeeName: null } })
  afterEach(cleanup)

  it('shows nothing to read-only people when nothing is linked', () => {
    const { container } = render(<TaskEmployeeLink taskId="t1" canEdit={false} />)
    expect(container.innerHTML).toBe('')
  })
  it('shows the linked name to read-only people without a change button', () => {
    link = { taskId: 't1', employeeId: 'e1', employeeName: 'Thandi Dlamini' }
    render(<TaskEmployeeLink taskId="t1" canEdit={false} />)
    expect(screen.getByText(/Thandi Dlamini/)).toBeTruthy()
    expect(screen.queryByText('Change')).toBeNull()
  })
  it('links an employee from the list', () => {
    render(<TaskEmployeeLink taskId="t1" canEdit />)
    fireEvent.click(screen.getByText('Link'))
    fireEvent.change(screen.getByLabelText('Employee'), { target: { value: 'e1' } })
    expect(mutate.mock.calls[0][0]).toBe('e1')
  })
  it('removes the link with "Not linked"', () => {
    link = { taskId: 't1', employeeId: 'e1', employeeName: 'Thandi Dlamini' }
    render(<TaskEmployeeLink taskId="t1" canEdit />)
    fireEvent.click(screen.getByText('Change'))
    fireEvent.change(screen.getByLabelText('Employee'), { target: { value: '' } })
    expect(mutate.mock.calls[0][0]).toBeNull()
  })
})
