import { describe, it, expect, vi, afterEach, beforeEach } from 'vitest'
import { render, screen, fireEvent, cleanup } from '@testing-library/react'

const save = vi.fn(), del = vi.fn()
let views: { id: string; name: string; filters: string }[] = []
vi.mock('./tasks.api', () => ({
  useSavedFilters: () => ({ data: views }),
  useSaveFilter: () => ({ mutate: save, isPending: false }),
  useDeleteSavedFilter: () => ({ mutate: del, isPending: false }),
}))
import { SavedViews } from './SavedViews'
import { NO_FILTERS, parseFilters, serialiseFilters } from './tasks.logic'

afterEach(cleanup)
beforeEach(() => { save.mockReset(); del.mockReset(); views = [] })

describe('saved filter text', () => {
  it('keeps only what is set and reads it back', () => {
    const f = { ...NO_FILTERS, overdue: true, tag: 'Urgent', q: ' roof ' }
    expect(serialiseFilters(f)).toBe('{"q":"roof","overdue":true,"tag":"Urgent"}')
    expect(parseFilters(serialiseFilters(f))).toEqual({ ...f, q: 'roof' })
    expect(serialiseFilters(NO_FILTERS)).toBe('{}')
  })
  it('ignores anything unreadable or of the wrong type', () => {
    expect(parseFilters('not json')).toEqual(NO_FILTERS)
    expect(parseFilters('[1,2]')).toEqual(NO_FILTERS)
    expect(parseFilters('{"overdue":"yes","priority":5,"tag":"X"}')).toEqual({ ...NO_FILTERS, tag: 'X' })
  })
})

describe('SavedViews', () => {
  it('shows nothing with no filters set and nothing saved', () => {
    const { container } = render(<SavedViews boardId="b1" filters={NO_FILTERS} onFilters={vi.fn()} />)
    expect(container.innerHTML).toBe('')
  })

  it('saves the current filters under the typed name', () => {
    render(<SavedViews boardId="b1" filters={{ ...NO_FILTERS, overdue: true }} onFilters={vi.fn()} />)
    fireEvent.click(screen.getByText('Save view'))
    fireEvent.change(screen.getByLabelText('Name this view'), { target: { value: '  Late jobs ' } })
    fireEvent.click(screen.getByText('Save'))
    expect(save.mock.calls[0][0]).toEqual({ name: 'Late jobs', filters: '{"overdue":true}' })
  })

  it('applies a saved view when chosen', () => {
    views = [{ id: 'v1', name: 'Late jobs', filters: '{"overdue":true,"tag":"Rush"}' }]
    const onFilters = vi.fn()
    render(<SavedViews boardId="b1" filters={NO_FILTERS} onFilters={onFilters} />)
    fireEvent.change(screen.getByLabelText('Saved views'), { target: { value: 'v1' } })
    expect(onFilters).toHaveBeenCalledWith({ ...NO_FILTERS, overdue: true, tag: 'Rush' })
  })

  it('offers to delete the view that is currently applied, and not to save it again', () => {
    views = [{ id: 'v1', name: 'Late jobs', filters: '{"overdue":true}' }]
    render(<SavedViews boardId="b1" filters={{ ...NO_FILTERS, overdue: true }} onFilters={vi.fn()} />)
    expect(screen.queryByText('Save view')).toBeNull()
    fireEvent.click(screen.getByLabelText('Delete saved view Late jobs'))
    expect(del).toHaveBeenCalledWith('v1')
  })
})
