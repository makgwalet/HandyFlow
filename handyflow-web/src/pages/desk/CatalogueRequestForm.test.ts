import { describe, it, expect } from 'vitest'
import { validateContact } from './CatalogueRequestForm'

describe('catalogue request contact check', () => {
  it('needs a name and a way to reach them', () => {
    expect(validateContact('', 'a@b.co', '')).toMatch(/name/)
    expect(validateContact('Ann', '', '')).toMatch(/email address or phone/)
    expect(validateContact('Ann', 'not-an-email', '')).toMatch(/valid email/)
    expect(validateContact('Ann', 'ann@example.com', '')).toBeNull()
    expect(validateContact('Ann', '', '082 000 0000')).toBeNull()
  })
})
