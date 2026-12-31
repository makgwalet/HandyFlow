// @vitest-environment jsdom
import { describe, it, expect, vi, afterEach } from 'vitest'
import { render, screen, fireEvent, cleanup } from '@testing-library/react'
import { Shield } from 'lucide-react'
import { LinkWait } from './LinkFrame'

afterEach(cleanup)
const wait = (status?: number) => { const onRetry = vi.fn(); render(<LinkWait Icon={Shield} title="Security at your site" loading={false} error={{ response: status ? { status } : undefined }} onRetry={onRetry} ask="your security company" />); return onRetry }

describe('a private link', () => {
  it('that is dead says who to ask, and offers no useless retry', () => {
    wait(404)
    expect(screen.getByText('This link does not work any more')).toBeTruthy()
    expect(screen.getByText(/Ask your security company for a new one/)).toBeTruthy()
    expect(screen.queryByRole('button')).toBeNull()
  })
  it.each([undefined, 500, 503, 429])('is not called dead when the server gave %s', status => {
    const again = wait(status)
    expect(screen.queryByText('This link does not work any more')).toBeNull()
    fireEvent.click(screen.getByRole('button', { name: 'Try again' }))
    expect(again).toHaveBeenCalled()
  })
})
