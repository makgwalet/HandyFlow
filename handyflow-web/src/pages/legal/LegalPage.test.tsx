import { afterEach, describe, it, expect } from 'vitest'
import { cleanup, render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { readFileSync } from 'node:fs'
import { LegalPage } from './LegalPage'

afterEach(cleanup)
const show = (body: string, updated = '') => render(<MemoryRouter><LegalPage text={{ title: 'Terms of Service', updated, body }} /></MemoryRouter>)

describe('LegalPage', () => {
  it('says plainly that nothing is published while there is no text', () => {
    show('')
    expect(screen.getByRole('heading', { name: 'Terms of Service' })).toBeTruthy()
    expect(screen.getByText(/have not published it yet/)).toBeTruthy()
  })
  it('shows the supplied text with its headings and date, and drops the notice', () => {
    show('# Payment\n\nYou pay monthly.\n\nYou may cancel.', '1 January 2027')
    expect(screen.getByRole('heading', { name: 'Payment' })).toBeTruthy()
    expect(screen.getByText('You may cancel.')).toBeTruthy()
    expect(screen.getByText('Last updated 1 January 2027')).toBeTruthy()
    expect(screen.queryByText(/have not published/)).toBeNull()
  })
  it('has public routes, beside /register, for both pages (H13)', () => {
    const app = readFileSync('src/App.tsx', 'utf8')
    for (const p of ['/terms', '/privacy']) expect(app).toMatch(new RegExp(`path="${p}"\\s+element=\\{<LegalPage`))
  })
})
