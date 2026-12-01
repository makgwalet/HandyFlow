import { readFileSync } from 'node:fs'
import { describe, expect, it } from 'vitest'

// A report digest is several lines (one per stage). Without pre-line they ran together as one paragraph in the drawer.
describe('NotificationDrawer message', () => {
  it('keeps the line breaks of the message', () => {
    const src = readFileSync('src/components/layout/NotificationDrawer.tsx', 'utf8')
    const line = src.split('\n').find(l => l.includes('{n.message}')) ?? ''
    expect(line).toContain("whiteSpace: 'pre-line'")
  })
})
