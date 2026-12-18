import { describe, it, expect, vi, afterEach, beforeEach } from 'vitest'
import { render, screen, fireEvent, cleanup } from '@testing-library/react'

const save = vi.fn()
let settings: { dailyDigest: boolean } | undefined = { dailyDigest: false }
vi.mock('./tasks.api', () => ({
  useTaskSettings: () => ({ data: settings, isLoading: false, isError: false }),
  useSaveTaskSettings: () => ({ mutate: save, isPending: false }),
}))
import { DigestSetting } from './DigestSetting'

describe('DigestSetting', () => {
  beforeEach(() => { save.mockReset(); settings = { dailyDigest: false } })
  afterEach(cleanup)

  it('starts off and turns on when ticked', () => {
    render(<DigestSetting />)
    const box = screen.getByRole('checkbox') as HTMLInputElement
    expect(box.checked).toBe(false)
    fireEvent.click(box)
    expect(save.mock.calls[0][0]).toEqual({ dailyDigest: true })
  })

  it('turns off when unticked', () => {
    settings = { dailyDigest: true }
    render(<DigestSetting />)
    fireEvent.click(screen.getByRole('checkbox'))
    expect(save.mock.calls[0][0]).toEqual({ dailyDigest: false })
  })

  it('shows nothing until the setting has loaded', () => {
    settings = undefined
    const { container } = render(<DigestSetting />)
    expect(container.innerHTML).toBe('')
  })
})
