import { describe, it, expect, vi, afterEach } from 'vitest'
import { render, screen, fireEvent, cleanup } from '@testing-library/react'
import { findTable, tableRows } from './htmlTable'

const saveCsv = vi.fn()
vi.mock('./tableCsv', async () => ({ ...(await vi.importActual<typeof import('./tableCsv')>('./tableCsv')), saveCsv: (...a: unknown[]) => saveCsv(...a) }))
import { TableExportButton } from './TableExportButton'

afterEach(() => { cleanup(); saveCsv.mockReset() })

const Sample = () => (
  <div>
    <table aria-label="Funnel by stage"><thead><tr><th>Stage</th><th>Leads</th></tr></thead>
      <tbody><tr><td>New</td><td> 12 </td></tr><tr><td>Won,
        big</td><td>3</td></tr></tbody></table>
    <table aria-label="Other"><tbody><tr><th>A</th></tr><tr><td>1</td></tr></tbody></table>
    <TableExportButton tableLabel="Funnel by stage" fileBase="CRM funnel" />
  </div>)

describe('tableRows', () => {
  it('reads headers and cells as plain trimmed text', () => {
    render(<Sample />)
    expect(tableRows(findTable('Funnel by stage')!)).toEqual({ headers: ['Stage', 'Leads'], rows: [['New', '12'], ['Won, big', '3']] })
  })
  it('finds a header row even without thead', () => {
    render(<Sample />)
    expect(tableRows(findTable('Other')!)).toEqual({ headers: ['A'], rows: [['1']] })
  })
  it('finds no table with another label', () => {
    render(<Sample />)
    expect(findTable('Nope')).toBeNull()
  })
})

describe('TableExportButton', () => {
  it('saves the table that is on the screen with a dated file name', () => {
    render(<Sample />)
    fireEvent.click(screen.getByRole('button', { name: 'Export Funnel by stage as CSV' }))
    expect(saveCsv).toHaveBeenCalledTimes(1)
    expect(saveCsv.mock.calls[0][0]).toBe('Stage,Leads\r\nNew,12\r\n"Won, big",3\r\n')
    expect(String(saveCsv.mock.calls[0][1])).toMatch(/^crm-funnel-\d{4}-\d{2}-\d{2}\.csv$/)
  })
  it('does nothing when its table is not on the screen', () => {
    render(<TableExportButton tableLabel="Gone" fileBase="x" />)
    fireEvent.click(screen.getByRole('button'))
    expect(saveCsv).not.toHaveBeenCalled()
  })
})
