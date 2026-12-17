import { describe, expect, it } from 'vitest'
import { referenceProblem } from './payment'

describe('referenceProblem', () => {
  it('needs a reference for card and EFT, not for cash', () => {
    expect(referenceProblem('', true)).toMatch(/Enter the approval/)
    expect(referenceProblem('', false)).toBeNull()
  })
  it('refuses anything that looks like a card number, with or without spaces and dashes', () => {
    expect(referenceProblem('4111 1111 1111 1111', true)).toMatch(/card number/)
    expect(referenceProblem('4111-1111-1111-1111', true)).toMatch(/card number/)
    expect(referenceProblem('4111111111111111', true)).toMatch(/card number/)
  })
  it('accepts a normal approval code', () => {
    expect(referenceProblem('AUTH 483920', true)).toBeNull()
    expect(referenceProblem('123456', true)).toBeNull()
  })
})
