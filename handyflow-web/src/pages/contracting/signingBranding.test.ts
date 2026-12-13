import { describe, it, expect } from 'vitest'
import { isDataImage, safeAccent } from './signingBranding'

describe('signing page branding', () => {
  it('accepts only a hex colour', () => {
    expect(safeAccent('#1B3A6B')).toBe('#1B3A6B')
    expect(safeAccent('red; background:url(x)')).toBeNull()
    expect(safeAccent(null)).toBeNull()
  })
  it('accepts only inline raster images', () => {
    expect(isDataImage('data:image/png;base64,iVBORw0KGgo=')).toBe(true)
    expect(isDataImage('data:image/svg+xml;base64,PHN2Zz4=')).toBe(false)
    expect(isDataImage('https://evil.test/x.png')).toBe(false)
    expect(isDataImage(undefined)).toBe(false)
  })
})
