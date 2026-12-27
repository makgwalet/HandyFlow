// src/pages/measures/measures.fixtures.ts — for the tests only.
import type { Definition, Figure, Home } from './measures.api'

export const definition = (over: Partial<Definition> = {}): Definition => ({
  key: 'invoicing.sales', module: 'invoicing', name: 'Sales', question: 'How much did we sell?', source: 'Invoices sent, less credit notes', counted: 'Amounts without VAT', kind: 'FINANCIAL', unit: 'MONEY', period: 'RANGE', scope: 'BRANCH', good: 'MORE', partName: 'Branch',
  oldestFirst: false, screen: '/invoices', columns: [{ name: 'number', label: 'Number', shown: 'TEXT' }, { name: 'amount', label: 'Without VAT', shown: 'MONEY' }], ...over,
})
export const figure = (over: Partial<Figure> = {}): Figure => ({ key: 'invoicing.sales', state: 'VALUE', value: '1200.50', previous: '1000.00', target: null, records: 2, parts: [{ name: 'Durban', value: '1000.50', records: 1 }, { name: 'Pretoria', value: '200.00', records: 1 }], note: null, from: '2026-12-01', to: '2026-12-27', period: 'This month', comparison: 'the same days last month', ...over })
export const late = definition({ key: 'fuel.loads-late', module: 'fuel', name: 'Loads late', question: 'Which loads should have been delivered by now?', unit: 'COUNT', period: 'NOW', good: 'LESS', partName: 'State' })
export const home = (over: Partial<Home> = {}): Home => ({
  from: 'STANDARD', roles: [], period: 'THIS_MONTH', unitId: null, today: '2026-12-27', tiles: [figure(), figure({ key: 'fuel.loads-late', value: '0', previous: null, comparison: null, records: 0, parts: [] })], available: [definition(), late, definition({ key: 'invoicing.overdue', name: 'Overdue invoices' })],
  units: [{ id: 'u1', name: 'Durban', type: 'BRANCH' }, { id: 'u2', name: 'Pretoria', type: 'BRANCH' }], periods: [{ key: 'THIS_MONTH', label: 'This month' }, { key: 'LAST_MONTH', label: 'Last month' }], ...over,
})
