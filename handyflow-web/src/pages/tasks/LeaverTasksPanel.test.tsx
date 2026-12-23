import { describe, it, expect, vi, afterEach, beforeEach } from 'vitest'
import { render, screen, fireEvent, cleanup } from '@testing-library/react'

let rows: unknown[] = []
vi.mock('./tasks.api', () => ({ useLeaverTasks: () => ({ data: rows, isLoading: false, isError: false }) }))
import { LeaverTasksPanel } from './LeaverTasksPanel'

describe('LeaverTasksPanel', () => {
  beforeEach(() => { rows = [] })
  afterEach(cleanup)
  it('shows nothing when there are none', () => {
    const { container } = render(<LeaverTasksPanel onOpenTask={() => {}} />)
    expect(container.innerHTML).toBe('')
  })
  it('lists each task with the person and opens it', () => {
    rows = [{ taskId: 't1', boardId: 'b1', boardName: 'Ops', title: 'Service truck', status: 'TODO', dueDate: null, assigneeId: null,
      employeeId: 'e1', employeeName: 'Thandi Dlamini', employeeStatus: 'TERMINATED' }]
    const open = vi.fn()
    render(<LeaverTasksPanel onOpenTask={open} />)
    expect(screen.getByText(/Thandi Dlamini · Left the company/)).toBeTruthy()
    fireEvent.click(screen.getByText('Service truck'))
    expect(open).toHaveBeenCalledWith({ boardId: 'b1', id: 't1' })
  })
})
