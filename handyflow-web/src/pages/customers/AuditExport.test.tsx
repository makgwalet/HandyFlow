import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest'
import { auditExport } from './audit.logic'
import { NO_AUDIT_FILTER } from './audit.logic'
import { downloadCsv } from './csvDownload'

const get = vi.fn()
vi.mock('../../api/client', () => ({ apiClient: { get: (...a: unknown[]) => get(...a) } }))
beforeEach(() => {
  get.mockReset(); get.mockResolvedValue({ data: new Blob(['x']), headers: { 'content-type': 'text/csv' } })
  URL.createObjectURL = vi.fn(() => 'blob:x'); URL.revokeObjectURL = vi.fn()
})
afterEach(() => vi.restoreAllMocks())

describe('auditExport', () => {
  it('sends the filters without a page and names the file by the range', () => {
    expect(auditExport(NO_AUDIT_FILTER, '2026-11-30')).toEqual({ params: {}, filename: 'crm-audit-2026-11-30.csv' })
    const f = { ...NO_AUDIT_FILTER, entityType: 'CUSTOMER' as const, actorId: 'u1', from: '2026-11-01', to: '2026-11-15' }
    expect(auditExport(f, '2026-11-30')).toEqual({ params: { entityType: 'CUSTOMER', actorId: 'u1', from: '2026-11-01', to: '2026-11-15' }, filename: 'crm-audit-2026-11-01-to-2026-11-15.csv' })
  })
  it('uses today when only a start date is chosen, and "start" when only an end date is', () => {
    expect(auditExport({ ...NO_AUDIT_FILTER, from: '2026-11-01' }, '2026-11-30').filename).toBe('crm-audit-2026-11-01-to-2026-11-30.csv')
    expect(auditExport({ ...NO_AUDIT_FILTER, to: '2026-11-15' }, '2026-11-30').filename).toBe('crm-audit-start-to-2026-11-15.csv')
  })
})

describe('downloadCsv', () => {
  it('asks for a blob with the parameters and starts a download', async () => {
    await downloadCsv('/x', { a: '1' }, 'f.csv')
    expect(get).toHaveBeenCalledWith('/x', { params: { a: '1' }, responseType: 'blob' })
    expect(URL.createObjectURL).toHaveBeenCalled()
  })
  it('throws the server message when it answers with JSON', async () => {
    get.mockResolvedValue({ data: new Blob([JSON.stringify({ message: 'Too many lines' })], { type: 'application/json' }), headers: { 'content-type': 'application/json' } })
    await expect(downloadCsv('/x', {}, 'f.csv')).rejects.toThrow('Too many lines')
  })
})
