import { describe, expect, it } from 'vitest'
import { photoProblem } from './snagPhotos'

describe('photoProblem', () => {
  it('accepts photos', () => { expect(photoProblem({ type: 'image/jpeg', size: 2_000_000 })).toBeNull(); expect(photoProblem({ type: 'image/HEIC', size: 5 })).toBeNull() })
  it('refuses other files, empty files and big files', () => {
    expect(photoProblem({ type: 'application/pdf', size: 100 })).toMatch(/Only photos/)
    expect(photoProblem({ type: 'image/svg+xml', size: 100 })).toMatch(/Only photos/)
    expect(photoProblem({ type: 'image/png', size: 0 })).toMatch(/empty/)
    expect(photoProblem({ type: 'image/png', size: 11 * 1024 * 1024 })).toMatch(/10 MB/)
  })
})
