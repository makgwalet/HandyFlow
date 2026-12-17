import { describe, it, expect, vi, afterEach } from 'vitest'
import { render, screen, fireEvent, cleanup } from '@testing-library/react'
import { TimeLogRow } from './TimeLogRow'
import type { TimeLog } from './tasks.types'

const log: TimeLog = { id: 'l1', userId: 'u1', userName: 'Sam Dube', hours: 2, description: 'site visit', loggedDate: '2026-12-01' }

describe('TimeLogRow', () => {
  afterEach(cleanup)
  it('shows no buttons when the caller may not change it', () => {
    render(<TimeLogRow log={log} canChange={false} busy={false} onSave={vi.fn()} onDelete={vi.fn()} />)
    expect(screen.queryByLabelText('Edit time entry')).toBeNull()
    expect(screen.queryByLabelText('Delete time entry')).toBeNull()
  })

  it('saves an edit with the new hours', () => {
    const onSave = vi.fn()
    render(<TimeLogRow log={log} canChange busy={false} onSave={onSave} onDelete={vi.fn()} />)
    fireEvent.click(screen.getByLabelText('Edit time entry'))
    fireEvent.change(screen.getByLabelText('Hours'), { target: { value: '3.5' } })
    fireEvent.click(screen.getByText('Save'))
    expect(onSave).toHaveBeenCalledWith({ hours: 3.5, description: 'site visit', loggedDate: '2026-12-01' })
  })

  it('will not save zero hours', () => {
    const onSave = vi.fn()
    render(<TimeLogRow log={log} canChange busy={false} onSave={onSave} onDelete={vi.fn()} />)
    fireEvent.click(screen.getByLabelText('Edit time entry'))
    fireEvent.change(screen.getByLabelText('Hours'), { target: { value: '0' } })
    fireEvent.click(screen.getByText('Save'))
    expect(onSave).not.toHaveBeenCalled()
  })

  it('asks before deleting, and cancel deletes nothing', () => {
    const onDelete = vi.fn()
    render(<TimeLogRow log={log} canChange busy={false} onSave={vi.fn()} onDelete={onDelete} />)
    fireEvent.click(screen.getByLabelText('Delete time entry'))
    expect(onDelete).not.toHaveBeenCalled()
    fireEvent.click(screen.getByText('Cancel'))
    expect(onDelete).not.toHaveBeenCalled()
  })

  it('deletes after confirming', () => {
    const onDelete = vi.fn()
    render(<TimeLogRow log={log} canChange busy={false} onSave={vi.fn()} onDelete={onDelete} />)
    fireEvent.click(screen.getByLabelText('Delete time entry'))
    fireEvent.click(screen.getByText('Delete'))
    expect(onDelete).toHaveBeenCalledTimes(1)
  })
})
