// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { cleanup, fireEvent, render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'

const post = vi.fn()
vi.mock('../../api/client', () => ({ apiClient: { post: (...a: any[]) => post(...a) } }))
import VerifyContractPage from './VerifyContractPage'
import { fileMatches, groups, headline, looksComplete, tidyCode, type ContractVerification } from './contractVerify'

const show = (url = '/verify-contract') => render(<MemoryRouter initialEntries={[url]}><VerifyContractPage /></MemoryRouter>)
const CODE = '3F9A-2C1E-77B0-4D1E'
const signed: ContractVerification = {
  contractNumber: 'CTR-2026-00012', title: 'Facilities SLA', status: 'SIGNED', recordDisposed: false,
  sentAt: '2026-12-02T07:14:09Z', signedAt: '2026-12-03T06:53:40Z', terminatedAt: null, endDate: '2028-12-31',
  parties: ['Khumalo Building Services (Pty) Ltd', 'Sandton Office Park Body Corporate'],
  textFingerprint: '3f9a2c1e77b04d1e9c2a5b6f8e0d1c3a4b5c6d7e8f90a1b2c3d4e5f60718293a', executedFileSha256: 'ab'.repeat(32), code: CODE,
}
beforeEach(() => post.mockReset())
afterEach(cleanup)

describe('contractVerify rules', () => {
  it('tidies a typed code into four groups and knows when it is complete', () => {
    expect(tidyCode('3f9a 2c1e-77b0 4d1e')).toBe(CODE)
    expect(looksComplete(CODE)).toBe(true)
    expect(looksComplete('3F9A-2C1E')).toBe(false)
    expect(tidyCode('zz3f9a')).toBe('3F9A')
  })
  it('groups a fingerprint by eight as on the certificate', () => {
    expect(groups('3f9a2c1e77b04d1e')).toBe('3f9a2c1e 77b04d1e')
  })
  it('words each status plainly', () => {
    expect(headline(signed)).toMatch(/signed by every party/)
    expect(headline({ ...signed, status: 'TERMINATED' })).toMatch(/since been terminated/)
    expect(headline({ ...signed, status: 'WITHDRAWN' })).toMatch(/never concluded/)
    expect(headline({ ...signed, status: 'SENT' })).toMatch(/not been signed by every party/)
  })
  it('matches a file hash without caring about case', () => {
    expect(fileMatches('AB'.repeat(32), signed)).toBe(true)
    expect(fileMatches('cd'.repeat(32), signed)).toBe(false)
    expect(fileMatches('ab'.repeat(32), { ...signed, executedFileSha256: null })).toBe(false)
  })
})

describe('VerifyContractPage', () => {
  it('keeps Check off until the code is complete', () => {
    show()
    const btn = screen.getByRole('button', { name: 'Check' }) as HTMLButtonElement
    expect(btn.disabled).toBe(true)
    fireEvent.change(screen.getByLabelText('Verification code'), { target: { value: '3f9a2c1e77b04d1e' } })
    expect(btn.disabled).toBe(false)
  })
  it('checks at once when opened from the QR code, with the code in the body', async () => {
    post.mockResolvedValue({ data: { data: signed } })
    show('/verify-contract?code=3F9A2C1E77B04D1E')
    expect(await screen.findByText('This contract is genuine and was signed by every party.')).toBeTruthy()
    expect(post).toHaveBeenCalledWith('/api/v1/public/contracts/verify', { code: CODE })
    expect(post).toHaveBeenCalledTimes(1)
    expect(screen.getByText('CTR-2026-00012 · Facilities SLA')).toBeTruthy()
    expect(screen.getByLabelText('Contract PDF file')).toBeTruthy()
  })
  it('says so when no contract matches', async () => {
    post.mockRejectedValueOnce({ response: { status: 404 } })
    show(`/verify-contract?code=${CODE}`)
    expect(await screen.findByText('No contract matches this code.')).toBeTruthy()
  })
  it('asks the reader to wait when rate limited', async () => {
    post.mockRejectedValueOnce({ response: { status: 429 } })
    show(`/verify-contract?code=${CODE}`)
    expect(await screen.findByRole('alert')).toBeTruthy()
  })
})
