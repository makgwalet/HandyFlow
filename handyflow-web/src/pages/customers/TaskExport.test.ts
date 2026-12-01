import { describe, it, expect } from 'vitest'
import { csvCell, tableCsv, csvFileName } from './tableCsv'
import { taskCsvRows, TASK_CSV_HEADERS, type Task } from './tasks.logic'

describe('csvCell', () => {
  it('quotes commas, quotes and line breaks', () => {
    expect(csvCell('a, b')).toBe('"a, b"')
    expect(csvCell('say "hi"')).toBe('"say ""hi"""')
    expect(csvCell('one\ntwo')).toBe('"one\ntwo"')
  })
  it('defuses formulas and writes nothing for missing values', () => {
    expect(csvCell('=SUM(A1)')).toBe("'=SUM(A1)")
    expect(csvCell('-5')).toBe("'-5")
    expect(csvCell(null)).toBe('')
    expect(csvCell(undefined)).toBe('')
    expect(csvCell(42)).toBe('42')
  })
})

describe('tableCsv and csvFileName', () => {
  it('writes a header and rows ending in CRLF', () => {
    expect(tableCsv(['A', 'B'], [['1', 'x,y'], ['2', '']])).toBe('A,B\r\n1,"x,y"\r\n2,\r\n')
  })
  it('makes a safe file name', () => {
    expect(csvFileName('My tasks!', '2026-11-30')).toBe('my-tasks-2026-11-30.csv')
    expect(csvFileName('  ', '2026-11-30')).toBe('export-2026-11-30.csv')
  })
})

const T = (o: Partial<Task>): Task => ({ id: '1', customerId: 'c', customerName: 'Tau Mining', dueDate: '2026-11-27', note: 'Call back', assignedTo: 'u1', priority: 'HIGH', completed: false, ...o })

describe('taskCsvRows', () => {
  it('has a header that matches the row width', () => {
    expect(taskCsvRows([T({})], 'u1', { u1: 'Sam' }, '2026-11-30')[0].length).toBe(TASK_CSV_HEADERS.length)
  })
  it('says how late an open task is, who has it and its priority', () => {
    const r = taskCsvRows([T({})], 'u1', { u1: 'Sam' }, '2026-11-30')[0]
    expect(r).toEqual(['Tau Mining', 'Call back', '2026-11-27', '3 days late', 'High', 'Me', '', ''])
    expect(taskCsvRows([T({ assignedTo: 'u2' })], 'u1', { u2: 'Thandi' }, '2026-11-30')[0][5]).toBe('Thandi')
    expect(taskCsvRows([T({ assignedTo: null })], 'u1', {}, '2026-11-30')[0][5]).toBe('Unassigned')
  })
  it('shows outcome and completion date for a finished task', () => {
    const r = taskCsvRows([T({ completed: true, outcome: 'NO_RESPONSE', completedAt: '2026-11-29T08:00:00Z' })], 'u1', {}, '2026-11-30')[0]
    expect(r.slice(3)).toEqual(['Done', 'High', 'Me', 'No response', '2026-11-29'])
  })
})
