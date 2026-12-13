import { describe, expect, it } from 'vitest'
import { canTryAgain, emailProblem, emailStatusLabel, type ContractEmailItem } from './contractEmailRules'

const mail = (status: string, attempts = 0): ContractEmailItem =>
  ({ id: status + attempts, to: 'a@b.co', subject: 's', status, attempts, lastError: null, createdAt: '2026-12-13T10:00:00Z', sentAt: null })

describe('contract email rules', () => {
  it('labels each state in plain words', () => {
    expect(emailStatusLabel(mail('SENT', 1))).toBe('Sent')
    expect(emailStatusLabel(mail('FAILED', 5))).toBe('Could not be sent')
    expect(emailStatusLabel(mail('PENDING', 0))).toBe('Waiting to be sent')
    expect(emailStatusLabel(mail('PENDING', 2))).toBe('Waiting to try again (tried 2)')
  })
  it('only a given-up email can be tried again', () => {
    expect(canTryAgain(mail('FAILED'))).toBe(true)
    expect(canTryAgain(mail('PENDING'))).toBe(false)
    expect(canTryAgain(mail('SENT'))).toBe(false)
  })
  it('says nothing when all is well and counts the failures otherwise', () => {
    expect(emailProblem([mail('SENT'), mail('PENDING')])).toBeNull()
    expect(emailProblem([mail('FAILED')])).toBe('1 email could not be sent.')
    expect(emailProblem([mail('FAILED', 5), mail('FAILED', 4)])).toBe('2 emails could not be sent.')
  })
})
