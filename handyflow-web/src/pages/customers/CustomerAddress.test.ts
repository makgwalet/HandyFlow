import { describe, it, expect } from 'vitest'
import { readFileSync } from 'node:fs'

// Reads the screen's source: the page is too large to render in a unit test, so this pins the wiring.
const src = readFileSync('src/pages/customers/CustomersPage.tsx', 'utf8')

describe('the open customer is in the address', () => {
  it('puts the open record in ?open= and takes it off when closed', () => {
    expect(src).toContain("setUrlParams({ open: viewingId }, { replace: true })")
    expect(src).toContain("else if (!viewingId && openId && loadingId.current !== openId) setUrlParams({}, { replace: true })")
  })
  it('only follows the address for a record that is not already open', () => {
    expect(src).toContain('if (!openId || openId === viewingId) { shownId.current = openId; return }')   // what it does is tested in CustomersAddress.test.tsx
  })
  it('drops the id when the record cannot be loaded', () => {
    expect(src).toMatch(/\.catch\(\(\) => \{ if \(!cancelled\) setUrlParams\(\{\}, \{ replace: true \}\) \}\)/)
  })
  it('counts the view and timeline panes as the record being open', () => {
    expect(src).toContain("(modal === 'view' || modal === 'timeline') && selectedCustomer")
  })
})
