// @vitest-environment jsdom
import { describe, it, expect, afterEach } from 'vitest'
import { render, screen, fireEvent, waitFor, cleanup } from '@testing-library/react'
import { useState } from 'react'
import { useConfirm } from './useConfirm'

function Harness() {
  const { ask, dialog } = useConfirm()
  const [result, setResult] = useState('none')
  return (
    <div>
      <button onClick={async () => setResult((await ask({ title: 'Remove it?', message: 'Gone for good.', confirmLabel: 'Remove' })) ? 'yes' : 'no')}>go</button>
      <span data-testid="r">{result}</span>
      {dialog}
    </div>
  )
}

describe('useConfirm', () => {
  afterEach(cleanup)
  it('resolves true when confirmed', async () => {
    render(<Harness />)
    fireEvent.click(screen.getByText('go'))
    expect(screen.getByText('Remove it?')).toBeTruthy()
    fireEvent.click(screen.getByText('Remove'))
    await waitFor(() => expect(screen.getByTestId('r').textContent).toBe('yes'))
    expect(screen.queryByText('Remove it?')).toBeNull()
  })
  it('resolves false when cancelled', async () => {
    render(<Harness />)
    fireEvent.click(screen.getByText('go'))
    fireEvent.click(screen.getByText('Cancel'))
    await waitFor(() => expect(screen.getByTestId('r').textContent).toBe('no'))
  })
})
