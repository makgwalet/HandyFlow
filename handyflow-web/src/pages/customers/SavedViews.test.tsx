import { describe, it, expect, vi, afterEach } from 'vitest'
import { render, screen, fireEvent, cleanup } from '@testing-library/react'
import { readFileSync } from 'node:fs'
import { SavedViews } from './SavedViews'
import { MAX_VIEWS, loadViews, nameProblem, parseViews, removeView, saveView, storeViews, viewsKey, type SavedView, type ViewState } from './views.logic'
import { NO_FILTERS } from './filters.logic'

const state = (over: Partial<ViewState> = {}): ViewState => ({ search: '', filters: NO_FILTERS, sort: 'name,asc', ...over })
afterEach(() => { cleanup(); window.localStorage.clear() })

describe('views logic', () => {
  it('saves under a name, replacing the same name whatever its case, and caps the list', () => {
    let list: SavedView[] = []
    list = saveView(list, ' Hot leads ', state({ search: 'a' }))
    list = saveView(list, 'hot LEADS', state({ search: 'b' }))
    expect(list.length).toBe(1)
    expect(list[0].name).toBe('hot LEADS')
    expect(list[0].state.search).toBe('b')
    for (let i = 0; i < MAX_VIEWS + 5; i++) list = saveView(list, `v${i}`, state())
    expect(list.length).toBe(MAX_VIEWS)
    expect(list[list.length - 1].name).toBe(`v${MAX_VIEWS + 4}`)
    expect(removeView(list, `v${MAX_VIEWS + 4}`).length).toBe(MAX_VIEWS - 1)
  })

  it('checks the name', () => {
    expect(nameProblem('  ')).toBe('Give the view a name')
    expect(nameProblem('x'.repeat(41))).toBe('Use at most 40 characters')
    expect(nameProblem('My leads')).toBeNull()
  })

  it('reads stored views safely', () => {
    expect(parseViews(null)).toEqual([])
    expect(parseViews('not json')).toEqual([])
    expect(parseViews('{"a":1}')).toEqual([])
    const got = parseViews(JSON.stringify([{ name: 'Ok', state: { search: 5, sort: 'taxNumber,asc', filters: { type: 'LEAD', unowned: 'yes', evil: 1 } } }, { name: '', state: {} }, 7]))
    expect(got.length).toBe(1)
    expect(got[0].state.sort).toBe('name,asc')
    expect(got[0].state.search).toBe('')
    expect(got[0].state.filters).toEqual({ ...NO_FILTERS, type: 'LEAD' })
  })

  it('keeps each user\'s views apart and survives blocked storage', () => {
    storeViews('u1', [{ name: 'A', state: state() }])
    expect(loadViews('u1').map(v => v.name)).toEqual(['A'])
    expect(loadViews('u2')).toEqual([])
    expect(viewsKey(null)).toBe('crm.customers.views.v1:anon')
    const spy = vi.spyOn(Storage.prototype, 'setItem').mockImplementation(() => { throw new Error('blocked') })
    expect(() => storeViews('u1', [])).not.toThrow()
    spy.mockRestore()
    const get = vi.spyOn(Storage.prototype, 'getItem').mockImplementation(() => { throw new Error('blocked') })
    expect(loadViews('u1')).toEqual([])
    get.mockRestore()
  })
})

describe('saved views control', () => {
  it('saves the current state under a name', () => {
    const onChange = vi.fn()
    render(<SavedViews views={[]} current={state({ search: 'acme' })} onChange={onChange} onApply={() => {}} />)
    fireEvent.click(screen.getByRole('button', { name: 'Save this view' }))
    const save = screen.getByRole('button', { name: 'Save' }) as HTMLButtonElement
    expect(save.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText('View name'), { target: { value: 'Acme only' } })
    fireEvent.click(save)
    expect(onChange).toHaveBeenCalledWith([{ name: 'Acme only', state: state({ search: 'acme' }) }])
  })

  it('applies and deletes a view', () => {
    const onApply = vi.fn(), onChange = vi.fn()
    const views = [{ name: 'Hot', state: state({ filters: { ...NO_FILTERS, type: 'LEAD' } }) }]
    render(<SavedViews views={views} current={state()} onChange={onChange} onApply={onApply} />)
    fireEvent.change(screen.getByLabelText('Saved views'), { target: { value: 'Hot' } })
    expect(onApply).toHaveBeenCalledWith(views[0].state)
    fireEvent.click(screen.getByRole('button', { name: 'Delete view Hot' }))
    expect(onChange).toHaveBeenCalledWith([])
  })
})

describe('page wiring', () => {
  it('loads views for the signed-in user and stores every change', () => {
    const src = readFileSync('src/pages/customers/CustomersPage.tsx', 'utf8')
    expect(src).toContain('useState<SavedView[]>(() => loadViews(userId))')
    expect(src).toContain('storeViews(userId, next)')
    expect(src).toContain('setSearchInput(st.search); setFilters(st.filters); setSort(st.sort)')
  })
})
