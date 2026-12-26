import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { act, cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { Link, MemoryRouter, Route, Routes, useLocation } from 'react-router-dom'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import axe from 'axe-core'
import { lazy, useState, type ReactNode } from 'react'
import { PartNotLoaded } from '../../lib/fetchPart'
import { toast, useToastStore } from '../../store/toast.store'
import { ask } from './ask'
import { ChartCard, steps } from './ChartCard'
import { AskHost, ConfirmDialog } from './ConfirmDialog'
import { DataGrid, type Column } from './DataGrid'
import { Dialog } from './Dialog'
import { EmptyState } from './EmptyState'
import { ErrorBoundary, Part } from './ErrorBoundary'
import { ErrorState } from './ErrorState'
import { FactTable } from './FactTable'
import { SelectField, TextField, TickField } from './fields'
import { Fields, Form, FormActions } from './Form'
import { localPage, toCsv, useGrid } from './grid'
import { Lookup, type LookupItem } from './Lookup'
import { Skeleton } from './Skeleton'
import StatTile from './StatTile'
import { Toaster } from './Toaster'
import { useForm } from './useForm'

const Where = () => { const l = useLocation(); return <i data-testid="where">{l.pathname + l.search}</i> }
const where = () => screen.getByTestId('where').textContent
const show = (ui: ReactNode, at = '/') => render(
  <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><MemoryRouter initialEntries={[at]}>{ui}<Where /></MemoryRouter></QueryClientProvider>)
/** Colours and layout need a browser: e2e/system.e2e.ts looks at those. */
const accessible = async () => expect((await axe.run(document.body, { rules: { 'color-contrast': { enabled: false }, region: { enabled: false } } })).violations.map(v => `${v.id}: ${v.nodes[0].html}`)).toEqual([])

beforeEach(() => { localStorage.clear(); useToastStore.setState({ toasts: [] }) })
afterEach(() => { cleanup(); vi.useRealTimers(); vi.restoreAllMocks() })

describe('Dialog', () => {
  function Page({ onClose = () => {} }: { onClose?: () => void }) {
    const [open, setOpen] = useState(false)
    return <><button onClick={() => setOpen(true)}>Open</button>{open && <Dialog title="Rename" onClose={() => { setOpen(false); onClose() }} actions={<><button>Cancel</button><button>Save</button></>}><TextField label="Name" value="" onChange={() => {}} /></Dialog>}</>
  }
  it('takes the focus, keeps it, closes on Escape and gives the focus back', async () => {
    const u = userEvent.setup(); show(<Page />)
    await u.click(screen.getByRole('button', { name: 'Open' }))
    expect(screen.getByRole('dialog', { name: 'Rename' }).getAttribute('aria-modal')).toBe('true')
    expect(document.activeElement).toBe(screen.getByLabelText('Name'))
    const inside = [...'xxxxx'].map(() => '')
    for (const i in inside) { await u.tab(); inside[i] = document.activeElement!.textContent || document.activeElement!.getAttribute('aria-label') || document.activeElement!.tagName }
    expect(inside).toEqual(['Cancel', 'Save', 'Close', 'INPUT', 'Cancel'])
    await u.tab({ shift: true }); await u.tab({ shift: true }); await u.tab({ shift: true })
    expect(document.activeElement!.textContent).toBe('Save')
    await accessible()
    await u.keyboard('{Escape}')
    expect(screen.queryByRole('dialog')).toBeNull()
    expect(document.activeElement).toBe(screen.getByRole('button', { name: 'Open' }))
  })

  it('lets the page scroll again when the last of several has closed', () => {
    show(<><Dialog title="A" onClose={() => {}} /><Dialog title="B" onClose={() => {}} /></>)
    expect(document.body.style.overflow).toBe('hidden')
    cleanup()
    expect(document.body.style.overflow).toBe('')
  })

  it('closes only the one on top, and nothing while something is being sent', async () => {
    const lower = vi.fn(), upper = vi.fn(), u = userEvent.setup()
    show(<><Dialog title="A" onClose={lower} /><Dialog title="B" onClose={upper} /></>)
    await u.keyboard('{Escape}')
    expect([lower.mock.calls.length, upper.mock.calls.length]).toEqual([0, 1])
    cleanup(); show(<Dialog title="A" onClose={lower} busy />)
    await u.keyboard('{Escape}')
    expect(lower).not.toHaveBeenCalled()
  })

  it('asks before what was typed is lost', async () => {
    const onClose = vi.fn(), u = userEvent.setup()
    function F() { const form = useForm({ initial: { name: '' }, save: async () => {} }); return <Dialog title="New" onClose={onClose}><Form form={form}><TextField label="Name" {...form.field('name')} /></Form></Dialog> }
    show(<F />)
    await u.type(screen.getByLabelText('Name'), 'x'); await u.keyboard('{Escape}')
    expect(onClose).not.toHaveBeenCalled()
    expect(document.activeElement).toBe(screen.getByRole('button', { name: 'Keep editing' }))
    await u.click(screen.getByRole('button', { name: 'Close without saving' }))
    expect(onClose).toHaveBeenCalledTimes(1)
  })

  it('ask() answers yes or no, with the careful answer in focus', async () => {
    const u = userEvent.setup(); show(<AskHost />)
    let first!: Promise<boolean>, second!: Promise<boolean>
    act(() => { first = ask({ title: 'Remove Fleet?', text: 'It closes on 28 February.', yes: 'Remove Fleet', danger: true }) })
    expect(document.activeElement).toBe(screen.getByRole('button', { name: 'Cancel' }))
    await accessible()
    await u.click(screen.getByRole('button', { name: 'Remove Fleet' }))
    expect(await first).toBe(true)
    act(() => { second = ask({ title: 'Sure?', yes: 'Do it' }) })
    await u.keyboard('{Escape}')
    expect(await second).toBe(false)
    expect(screen.queryByRole('alertdialog')).toBeNull()
  })

  it('a confirmation stays open and says why the server refused', () => {
    show(<ConfirmDialog title="Delete?" yes="Delete role" onYes={() => {}} onNo={() => {}} error={{ response: { status: 409, data: { message: 'Two people hold it' } } }} />)
    expect(screen.getByRole('alert').textContent).toBe('Two people hold it')
  })
})

describe('Form', () => {
  const save = vi.fn()
  function F({ initial = { name: 'Zeta', email: '', news: false } }) {
    const form = useForm({ initial, check: v => ({ name: !v.name.trim() && 'Enter a name.', email: !v.email.includes('@') && 'Enter an email address.' }), save })
    return <Form form={form}><Fields title="You"><TextField label="Name" {...form.field('name')} /><TextField label="Email" hint="We write to you here." {...form.field('email')} /><TickField label="News" {...form.tick('news')} /></Fields><FormActions form={form} save="Save" saved="Saved" /></Form>
  }
  beforeEach(() => save.mockReset().mockResolvedValue(null))
  const email = () => screen.getByLabelText('Email')

  it('checks a field when it is left, forgets the problem while typing, and ties label, hint and problem to the box', async () => {
    const u = userEvent.setup(); show(<F />)
    await u.click(email())
    expect(screen.queryByText('Enter an email address.')).toBeNull()
    await u.tab()
    expect(email().getAttribute('aria-invalid')).toBe('true')
    expect(email().getAttribute('aria-describedby')!.split(' ').map(i => document.getElementById(i)!.textContent)).toEqual(['We write to you here.', 'Enter an email address.'])
    await accessible()
    await u.type(email(), 'a')
    expect(screen.queryByText('Enter an email address.')).toBeNull()
  })

  it('sums up what is wrong, takes the focus there and leads to each field', async () => {
    const u = userEvent.setup(); show(<F />)
    expect((screen.getByRole('button', { name: 'Save' }) as HTMLButtonElement).disabled).toBe(true)   // nothing to save yet
    await u.clear(screen.getByLabelText('Name')); await u.click(screen.getByRole('button', { name: 'Save' }))
    const summary = screen.getByRole('alert')
    expect(document.activeElement).toBe(summary)
    expect(within(summary).getAllByRole('link').map(l => l.textContent)).toEqual(['Enter a name.', 'Enter an email address.'])
    await u.click(within(summary).getByRole('link', { name: 'Enter an email address.' }))
    expect(document.activeElement).toBe(email())
    expect(save).not.toHaveBeenCalled()
  })

  it('sends once, keeps what was typed when it fails, and says when it is saved', async () => {
    const u = userEvent.setup(); show(<F />)
    let fail: (e: unknown) => void = () => {}
    save.mockImplementationOnce(() => new Promise((_, no) => { fail = no }))
    await u.type(email(), 'a@b.co'); await u.click(screen.getByLabelText('News')); await u.dblClick(screen.getByRole('button', { name: 'Save' }))
    expect(save).toHaveBeenCalledTimes(1)
    act(() => fail({ response: { status: 409, data: { message: 'Somebody else changed it' } } }))
    expect(await screen.findByText('Somebody else changed it')).toBeTruthy()
    expect((email() as HTMLInputElement).value).toBe('a@b.co')
    save.mockClear(); await u.click(screen.getByRole('button', { name: 'Save' }))
    expect(await screen.findByText('Saved')).toBeTruthy()
    expect(save.mock.calls).toEqual([[{ name: 'Zeta', email: 'a@b.co', news: true }]])
  })

  it('follows the server while it is untouched, and never throws away what was typed', async () => {
    const u = userEvent.setup()
    function Page() { const [n, setN] = useState(1); return <><button onClick={() => setN(n + 1)}>New data</button><F initial={{ name: `Zeta ${n}`, email: 'a@b', news: false }} /></> }
    show(<Page />)
    await u.click(screen.getByRole('button', { name: 'New data' }))
    expect((screen.getByLabelText('Name') as HTMLInputElement).value).toBe('Zeta 2')
    await u.type(screen.getByLabelText('Name'), '!'); await u.click(screen.getByRole('button', { name: 'New data' }))
    expect((screen.getByLabelText('Name') as HTMLInputElement).value).toBe('Zeta 2!')
  })

  it('asks before a link of the app or a closed tab loses unsaved work', async () => {
    const u = userEvent.setup()
    show(<><AskHost /><Link to="/elsewhere">Away</Link><F /></>)
    await u.type(email(), 'a')
    const leave = new Event('beforeunload', { cancelable: true }); window.dispatchEvent(leave)
    expect(leave.defaultPrevented).toBe(true)
    await u.click(screen.getByRole('link', { name: 'Away' }))
    expect(where()).toBe('/')
    await u.click(screen.getByRole('button', { name: 'Stay here' })); expect(where()).toBe('/')
    await u.click(screen.getByRole('link', { name: 'Away' })); await u.click(screen.getByRole('button', { name: 'Leave without saving' }))
    await waitFor(() => expect(where()).toBe('/elsewhere'))
  })

  it('complains to the developer about a group of more than seven', () => {
    const error = vi.spyOn(console, 'error').mockImplementation(() => {})
    show(<Fields title="Long">{Array.from({ length: 8 }, (_, i) => <TextField key={i} label={`F${i}`} value="" onChange={() => {}} />)}</Fields>)
    expect(error.mock.calls[0][0]).toMatch(/more than 7 fields/)
  })

  it('keeps showing a saved choice that is no longer on the list', () => {
    show(<SelectField label="Bank" none="Choose" options={['ABSA']} value="Saambou" onChange={() => {}} />)
    expect((screen.getByLabelText('Bank') as HTMLSelectElement).selectedOptions[0].textContent).toBe('Saambou')
  })
})

describe('Lookup', () => {
  const people: LookupItem[] = Array.from({ length: 45 }, (_, i) => ({ id: `p${i}`, name: `Thandi ${i}`, detail: `EMP${i}`, inactive: i === 2 }))
  const answer = async (text: string, page: number) => { const all = people.filter(p => p.name.toLowerCase().includes(text.toLowerCase())); return { items: all.slice(page * 20, (page + 1) * 20), more: all.length > (page + 1) * 20 } }
  const search = vi.fn(answer)
  function L(p: Partial<Parameters<typeof Lookup>[0]>) { const [v, setV] = useState<LookupItem | null>(p.value ?? null); return <Lookup label="Employee" kind="employees" search={search} {...p} value={v} onChange={i => { setV(i); p.onChange?.(i) }} /> }
  const box = () => screen.getByRole('combobox', { name: 'Employee' }) as HTMLInputElement
  const at = () => document.getElementById(box().getAttribute('aria-activedescendant') ?? '')?.textContent
  beforeEach(() => { search.mockReset().mockImplementation(answer) })

  it('waits for two characters and a pause, then asks the server once', async () => {
    const u = userEvent.setup(); show(<L />)
    await u.type(box(), 't'); await new Promise(r => setTimeout(r, 300))
    expect(search).not.toHaveBeenCalled()
    expect(screen.getByText('Type at least two letters.')).toBeTruthy()
    await u.type(box(), 'handi')
    expect((await screen.findAllByRole('option')).length).toBe(20)
    expect(search.mock.calls).toEqual([['thandi', 0]])
    await accessible()
  })

  it('works with the keyboard alone: arrows, Home, End, Enter, Escape', async () => {
    const onChange = vi.fn(), u = userEvent.setup(); show(<L onChange={onChange} />)
    await u.tab(); await u.keyboard('thandi 1'); await screen.findAllByRole('option')
    await u.keyboard('{ArrowDown}'); expect(at()).toMatch(/^Thandi 1EMP1$/)
    await u.keyboard('{ArrowDown}'); expect(at()).toMatch(/^Thandi 10/)
    await u.keyboard('{End}'); expect(at()).toMatch(/^Thandi 19/)
    await u.keyboard('{Home}{Enter}')
    expect(onChange).toHaveBeenCalledWith(people[1])
    expect(box().value).toBe('Thandi 1')
    expect(document.activeElement).toBe(box())
    await u.keyboard('{ArrowDown}thandi{Escape}')
    expect(screen.queryByRole('listbox')).toBeNull()
    expect(box().value).toBe('Thandi 1')
  })

  it('fetches twenty more near the end', async () => {
    const u = userEvent.setup(); show(<L />)
    await u.type(box(), 'thandi'); await screen.findAllByRole('option')
    await u.keyboard('{ArrowUp}')
    await waitFor(() => expect(screen.getAllByRole('option').length).toBe(40))
    expect(search.mock.calls.at(-1)).toEqual(['thandi', 1])
  })

  it('opens with recent picks, then common ones, and remembers a pick', async () => {
    const u = userEvent.setup(); show(<L common={async () => [people[1], people[7]]} />)
    await u.type(box(), 'thandi 1'); await u.click((await screen.findAllByRole('option'))[0])
    await u.click(screen.getByRole('button', { name: 'Clear Employee' })); await u.click(box())
    await waitFor(() => expect(screen.getAllByRole('option').map(o => o.textContent)).toEqual(['RecentThandi 1EMP1', 'CommonThandi 7EMP7']))
  })

  it('does not choose somebody inactive, but still shows one that was chosen before', async () => {
    const onChange = vi.fn(), u = userEvent.setup(); show(<L onChange={onChange} value={{ ...people[2] }} />)
    expect(box().value).toBe('Thandi 2'); expect(screen.getByText('Inactive')).toBeTruthy()
    await u.type(box(), 'thandi 2'); await u.click((await screen.findAllByRole('option'))[0])
    expect(onChange).not.toHaveBeenCalled()
  })

  it('offers to create what was not found, and to try again after a failure', async () => {
    const onCreate = vi.fn(), u = userEvent.setup(); show(<L onCreate={onCreate} />)
    await u.type(box(), 'Nobody'); await u.click(await screen.findByRole('option', { name: 'Create “Nobody”' }))
    expect(onCreate).toHaveBeenCalledWith('Nobody')
    search.mockRejectedValueOnce(Object.assign(new Error('Network Error'), { code: 'ERR_NETWORK' }))
    await u.type(box(), 'thandi')
    expect((await screen.findByRole('alert')).textContent).toMatch(/Can't reach the server/)
    await u.click(screen.getByRole('button', { name: 'Try again' }))
    expect((await screen.findAllByRole('option')).length).toBe(20)
  })
})

describe('DataGrid', () => {
  interface Row { id: string; name: string; city: string | null; owed: number }
  const rows: Row[] = Array.from({ length: 60 }, (_, i) => ({ id: `r${i}`, name: `Client ${String(i).padStart(2, '0')}`, city: i === 0 ? null : i % 2 ? 'Durban' : 'Pretoria', owed: i }))
  const columns: Column<Row>[] = [
    { key: 'name', title: 'Client', sort: true, cell: r => r.name, text: r => r.name }, { key: 'city', title: 'City', sort: true, cell: r => r.city ?? '—', text: r => r.city },
    { key: 'owed', title: 'Owed', sort: true, number: true, cell: r => r.owed, text: r => r.owed }, { key: 'note', title: 'Note', extra: true, cell: () => 'n' }, { key: 'do', title: 'Actions', quiet: true, cell: r => <button>Open {r.name}</button> },
  ]
  function G({ data = rows, ...p }: { data?: Row[] } & Partial<Parameters<typeof DataGrid<Row>>[0]>) {
    const grid = useGrid({ sort: 'name', filters: ['city'] })
    const page = localPage(data, grid, { text: r => `${r.name} ${r.city}`, by: { name: r => r.name, city: r => r.city, owed: r => r.owed }, keep: (r, f) => !f.city || r.city === f.city })
    return <DataGrid id="clients" caption="Clients" grid={grid} query={{ data: page }} columns={columns} rowKey={r => r.id} search="Search clients" empty={<EmptyState title="No clients yet" text="Add your first." />}
      filters={<SelectField label="City" none="Every city" options={['Durban', 'Pretoria']} value={grid.filters.city} onChange={v => grid.setFilter('city', v)} />} exports={{ fileName: 'clients', all: () => page.matching }} {...p} />
  }
  const names = () => screen.getAllByRole('rowheader').map(r => r.textContent)

  it('pages, and orders by a heading, with the state in the address and said to a screen reader', async () => {
    const u = userEvent.setup(); show(<G />)
    expect(names().length).toBe(25); expect(screen.getByText('1 to 25 of 60')).toBeTruthy()
    await accessible()
    await u.click(screen.getByRole('button', { name: 'Next' }))
    expect(where()).toBe('/?page=2'); expect(names()[0]).toBe('Client 25')
    expect(document.activeElement!.className).toBe('hf-grid-body')
    await u.click(screen.getByRole('button', { name: 'Owed' })); await u.click(screen.getByRole('button', { name: 'Owed' }))
    expect(where()).toBe('/?sort=-owed'); expect(names()[0]).toBe('Client 59')
    expect(screen.getByRole('columnheader', { name: 'Owed' }).getAttribute('aria-sort')).toBe('descending')
    await u.selectOptions(screen.getByLabelText('Rows'), '100'); expect(names().length).toBe(60)
  })

  it('puts nothing last, whichever way it is ordered', () => {
    for (const s of ['city', '-city']) expect(localPage(rows, { page: 0, size: 100, sort: s, search: '', filters: {} }, { text: r => r.name, by: { city: r => r.city } }).rows.at(-1)!.id).toBe('r0')
  })

  it('filters, counts the filters and clears them all', async () => {
    const u = userEvent.setup(); show(<G />, '/?tab=team&city=Durban')
    expect(screen.getByText('1 to 25 of 30')).toBeTruthy()
    await u.type(screen.getByRole('searchbox', { name: 'Search clients' }), 'zzz')
    expect(await screen.findByText('Nothing matches')).toBeTruthy()
    await u.click(screen.getByRole('button', { name: 'Clear all (2)' }))
    expect(names().length).toBe(25); expect(where()).toBe('/?tab=team')   // what is not its own is left alone
    expect((screen.getByRole('searchbox') as HTMLInputElement).value).toBe('')
  })

  it('remembers hidden and extra columns, and saved views', async () => {
    const u = userEvent.setup(); show(<G />, '/?city=Durban&sort=-owed')
    await u.click(screen.getByRole('button', { name: 'Columns' }))
    await u.click(screen.getByRole('checkbox', { name: 'City' })); await u.click(screen.getByRole('checkbox', { name: 'Note' })); await u.keyboard('{Escape}')
    expect(screen.queryByRole('checkbox')).toBeNull()
    expect(screen.getAllByRole('columnheader').map(h => h.textContent)).toEqual(['Client', 'Owed', 'Note', 'Actions'])
    await u.click(screen.getByRole('button', { name: 'Views' })); await u.type(screen.getByLabelText(/Save this search/), 'Durban first'); await u.click(screen.getByRole('button', { name: 'Save view' }))
    cleanup(); show(<G />)
    expect(screen.getAllByRole('columnheader').map(h => h.textContent)).toEqual(['Client', 'Owed', 'Note', 'Actions'])
    await u.click(screen.getByRole('button', { name: 'Views' })); await u.click(screen.getByRole('button', { name: 'Durban first' }))
    expect(new URLSearchParams(where()!.slice(1)).toString().split('&').sort()).toEqual(['city=Durban', 'sort=-owed'])
  })

  it('goes back when the page it was on is gone', async () => {
    show(<G data={rows.slice(0, 30)} />, '/?page=9')
    await waitFor(() => expect(names()).toHaveLength(5))
  })

  it('tells empty from failed from loading, and keeps old rows when a refresh fails', () => {
    show(<G data={[]} />); expect(screen.getByText('No clients yet')).toBeTruthy(); expect(screen.queryByRole('searchbox')).toBeNull(); cleanup()
    const refetch = vi.fn(), error = { response: { status: 500, headers: { 'x-reference': 'K7QM-4RTP' }, data: {} } }
    show(<G query={{ data: undefined, isError: true, error, refetch }} />)
    expect(screen.getByRole('alert').textContent).toMatch(/We could not load clients.*K7QM-4RTP/)
    fireEvent.click(screen.getByRole('button', { name: 'Try again' })); expect(refetch).toHaveBeenCalled(); cleanup()
    show(<G query={{ data: undefined }} />); expect(screen.getByRole('status', { name: 'Loading Clients' })).toBeTruthy(); cleanup()
    show(<G query={{ data: { rows: rows.slice(0, 2), total: 2 }, isError: true, error, refetch }} />)
    expect(names()).toHaveLength(2); expect(screen.getByRole('alert').textContent).toMatch(/may be out of date/)
  })

  it('exports every match, sends more than 5 000 rows to the background, and disarms formulas', async () => {
    const u = userEvent.setup(), all = vi.fn(() => rows), inBackground = vi.fn(async () => {})
    URL.createObjectURL = vi.fn(() => 'blob:x'); URL.revokeObjectURL = vi.fn(); vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => {})
    show(<G exports={{ fileName: 'c', all, inBackground }} />); await u.click(screen.getByRole('button', { name: 'Export' }))
    await screen.findByText('Exported.'); expect(all).toHaveBeenCalled(); expect(inBackground).not.toHaveBeenCalled(); cleanup()
    show(<G exports={{ fileName: 'c', all, inBackground }} query={{ data: { rows: rows.slice(0, 25), total: 5001 } }} />); await u.click(screen.getByRole('button', { name: 'Export' }))
    await screen.findByText(/tell you when it is ready/); expect(inBackground).toHaveBeenCalledTimes(1); cleanup()
    show(<G exports={{ fileName: 'c', all }} query={{ data: { rows: rows.slice(0, 25), total: 5001 } }} />); await u.click(screen.getByRole('button', { name: 'Export' }))
    await screen.findByText(/Use a filter/)
    expect(toCsv(['Name', 'Owed'], [['=HYPERLINK("x")', -5], ['a, b', null]])).toBe('\uFEFFName,Owed\r\n"\'=HYPERLINK(""x"")",-5\r\n"a, b",')
  })
})

describe('Toast', () => {
  it('is spoken from a region that was there before, stays while it is read, and errors stay longer', () => {
    vi.useFakeTimers(); show(<Toaster />)
    const calm = document.querySelector('.hf-toasts [role=status]')!, urgent = document.querySelector('.hf-toasts [role=alert]')!
    act(() => { toast.success('Saved'); toast.error('It failed') })
    expect(calm.textContent).toBe('Saved'); expect(urgent.textContent).toBe('It failed')
    fireEvent.mouseEnter(screen.getByText('Saved').parentElement!)
    act(() => { vi.advanceTimersByTime(8000) }); expect(calm.textContent).toBe('Saved'); expect(urgent.textContent).toBe('It failed')
    fireEvent.mouseLeave(screen.getByText('Saved').parentElement!)
    act(() => { vi.advanceTimersByTime(4000) }); expect(calm.textContent).toBe(''); expect(urgent.textContent).toBe('')
    act(() => toast.info('Again')); fireEvent.click(screen.getByRole('button', { name: 'Dismiss' })); expect(calm.textContent).toBe('')
  })
})

describe('Skeleton, EmptyState, ErrorState, StatTile, FactTable', () => {
  it('say what they are to a screen reader', async () => {
    show(<>{(['page', 'rows', 'tiles', 'form', 'chart'] as const).map(s => <Skeleton key={s} shape={s} label={`Loading ${s}`} />)}
      <EmptyState title="No invoices" text="They appear here once sent." action={<button>Create one</button>} />
      <ErrorState title="Not loaded" error={{ response: { status: 403, headers: { 'x-reference': 'AB' } } }} onRetry={() => {}} />
      <StatTile label="Customers" value={0} to="/customers" /><StatTile label="Quotes" value={undefined} /><StatTile label="Paid" value={undefined} loading />
      <FactTable caption="Sum" columns={[{ title: 'What' }, { title: 'Rand', number: true }]} rows={[{ key: 't', strong: true, cells: ['Total', 'R 5'] }]} /></>)
    expect(screen.getAllByRole('status').map(s => s.getAttribute('aria-label'))).toEqual(['Loading page', 'Loading rows', 'Loading tiles', 'Loading form', 'Loading chart'])
    expect(screen.getByRole('alert').textContent).toMatch(/You don't have permission.*Reference for support: AB/)
    expect(screen.getByRole('link', { name: /0.*Customers/ }).getAttribute('href')).toBe('/customers')   // zero is a number
    expect(screen.getByText('No data yet')).toBeTruthy()
    expect(screen.getByRole('rowheader', { name: 'Total' })).toBeTruthy()
    await accessible()
  })
})

describe('ChartCard', () => {
  const months = ['Jan', 'Feb', 'Mar'].map((label, i) => ({ label, values: [100 * (i + 1), i === 1 ? null : 50] }))
  const base = { question: 'Are sales growing?', unit: 'Rand', period: 'Jan to Mar 2027', series: ['This year', 'Last year'], rows: months, format: (n: number) => `R ${n}` }

  it.each(['line', 'columns', 'bars', 'parts'] as const)('%s has the question, unit and period, and the same data as a table', async kind => {
    const u = userEvent.setup(); show(<ChartCard {...base} kind={kind} comparison="Against 2026" to="/invoices" />)
    expect(screen.getByRole('figure', { name: base.question })).toBeTruthy()
    expect(screen.getByText('Rand · Jan to Mar 2027 · Against 2026')).toBeTruthy()
    const table = screen.getByRole('table')
    expect(within(table).getAllByRole('row').map(r => r.textContent)).toEqual(['NameThis yearLast year', 'JanR 100R 50', 'FebR 200Not known', 'MarR 300R 50'])
    await accessible()
    await u.click(screen.getByRole('button', { name: 'Show table' }))
    expect(document.querySelector('.hf-chart .scroll')).toBeTruthy()
    expect(screen.getByRole('button', { name: 'Show chart' })).toBeTruthy()
  })

  it('reads each point with the arrow keys', async () => {
    const u = userEvent.setup(); show(<ChartCard {...base} kind="line" />)
    act(() => screen.getByRole('group', { name: /Use the left and right arrows/ }).focus())
    await u.keyboard('{ArrowRight}{ArrowRight}'); expect(screen.getByRole('status').textContent).toBe('Feb: This year R 200, Last year Not known')
    await u.keyboard('{End}'); expect(screen.getByRole('status').textContent).toMatch(/^Mar/)
    await u.keyboard('{Escape}'); expect(screen.getByRole('status').textContent).toBe('')
  })

  it('never divides a whole into more than five parts, and keeps them all in the table', () => {
    const rows = [9, 8, 7, 6, 5, 4, 3].map((v, i) => ({ label: `P${i}`, values: [v] }))
    show(<ChartCard {...base} kind="parts" series={['Fuel']} rows={rows} />)
    expect(document.querySelectorAll('.parts > span')).toHaveLength(5)
    expect(document.querySelector('.legend')!.textContent).toMatch(/Other.*R 12/)
    expect(within(screen.getByRole('table')).getAllByRole('row')).toHaveLength(8)
  })

  it('says why there is nothing, which is not the same as zero', () => {
    show(<ChartCard {...base} kind="line" rows={[{ label: 'Jan', values: [null] }]} empty="No sales yet." />)
    expect(screen.getByText('No sales yet.')).toBeTruthy(); expect(screen.queryByRole('button')).toBeNull()
  })

  it('has clean numbers along the side', () => {
    expect(steps(0, 87)).toEqual([0, 50, 100]); expect(steps(-30, 60)).toEqual([-50, 0, 50, 100]); expect(steps(0, 0)).toEqual([0]); expect(steps(0, 0.3)).toEqual([0, 0.1, 0.2, 0.3])
  })
})

describe('ErrorBoundary', () => {
  beforeEach(() => { vi.spyOn(console, 'error').mockImplementation(() => {}) })
  const Bad = ({ when }: { when: () => boolean }) => { if (when()) throw new Error('boom'); return <p>Works</p> }

  it('keeps a failure in its section: the menu and the rest stay, and it can be tried again', () => {
    let bad = true
    show(<><nav>Menu</nav><ErrorBoundary name="Tanks"><Bad when={() => bad} /></ErrorBoundary><ErrorBoundary name="Receipts"><p>Receipts here</p></ErrorBoundary></>)
    expect(screen.getByText('Menu')).toBeTruthy(); expect(screen.getByText('Receipts here')).toBeTruthy()
    expect(screen.getByRole('alert').textContent).toMatch(/Tanks ran into a problem/)
    expect(screen.getByRole('alert').textContent).not.toMatch(/boom/)
    bad = false; fireEvent.click(screen.getByRole('button', { name: 'Try again' })); expect(screen.getByText('Works')).toBeTruthy()
  })

  it('gives the next page a new chance', async () => {
    const u = userEvent.setup()
    const Page = () => { const { pathname } = useLocation(); return <Part name="This page" resetKey={pathname}><Routes><Route path="/" element={<Bad when={() => true} />} /><Route path="/fine" element={<p>Fine</p>} /></Routes></Part> }
    show(<><Link to="/fine">Go</Link><Page /></>)
    expect(screen.getByRole('alert')).toBeTruthy()
    await u.click(screen.getByRole('link', { name: 'Go' }))
    expect(screen.getByText('Fine')).toBeTruthy(); expect(screen.queryByRole('alert')).toBeNull()
  })

  it('shows a place for a part that is on its way, and says so when it cannot come', async () => {
    const Never = lazy(() => new Promise<never>(() => {})), Lost = lazy(() => Promise.reject(new PartNotLoaded(true)))
    show(<><Part name="Fuel"><Never /></Part><Part name="Fleet"><Lost /></Part></>)
    expect(screen.getByRole('status', { name: 'Loading Fuel' })).toBeTruthy()
    expect((await screen.findByRole('alert')).textContent).toMatch(/not on this device yet.*Open it once with a connection/)
  })
})
