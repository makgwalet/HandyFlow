import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'

vi.mock('../api/pos', async (real) => ({ ...(await real<typeof import('../api/pos')>()), login: vi.fn() }))
import { login } from '../api/pos'
import { LockScreen } from './LockScreen'
import { useSession } from '../store/session'
const loginMock = login as unknown as ReturnType<typeof vi.fn>

beforeEach(() => {
  cleanup(); loginMock.mockReset()
  useSession.setState({ user: { userId: 'u1', email: 'a@b.co.za', name: 'Thandi', permissions: ['POS_SELL'] }, token: 'old', locked: true })
})
afterEach(cleanup)

const type = (v: string) => fireEvent.change(screen.getByLabelText('Password'), { target: { value: v } })
const press = () => fireEvent.click(screen.getByRole('button', { name: 'Unlock' }))

describe('LockScreen', () => {
  it('unlocks with the right password for the same account and takes the fresh token', async () => {
    loginMock.mockResolvedValue({ userId: 'u1', accessToken: 'new' })
    render(<LockScreen />); type('pw'); press()
    await waitFor(() => expect(useSession.getState().locked).toBe(false))
    expect(useSession.getState().token).toBe('new')
    expect(loginMock.mock.calls[0][0]).toBe('a@b.co.za')
  })

  it('stays locked on a wrong password and holds the till after five tries', async () => {
    loginMock.mockRejectedValue({ response: { data: { message: 'Bad credentials' } } })
    render(<LockScreen />)
    for (let i = 0; i < 5; i++) { type('x'); press(); await waitFor(() => expect(loginMock).toHaveBeenCalledTimes(i + 1)); await screen.findByRole('alert') }
    expect(useSession.getState().locked).toBe(true)
    type('x'); press()
    expect((await screen.findByRole('alert')).textContent).toMatch(/Too many tries/)
    expect(loginMock).toHaveBeenCalledTimes(5)
  })

  it('will not unlock when a different account answers', async () => {
    loginMock.mockResolvedValue({ userId: 'u2', accessToken: 'other' })
    render(<LockScreen />); type('pw'); press()
    expect((await screen.findByRole('alert')).textContent).toMatch(/not the account/)
    expect(useSession.getState().locked).toBe(true)
    expect(useSession.getState().token).toBe('old')
  })

  it('clears the password box after every try, and needs a second tap to hand over to someone else', async () => {
    loginMock.mockRejectedValue(new Error('x'))
    render(<LockScreen />); type('secret'); press()
    await waitFor(() => expect((screen.getByLabelText('Password') as HTMLInputElement).value).toBe(''))
    fireEvent.click(screen.getByRole('button', { name: 'Someone else is taking over' }))
    expect(useSession.getState().user).not.toBeNull()
    fireEvent.click(screen.getByRole('button', { name: /Clear and sign in as someone else/ }))
    expect(useSession.getState().user).toBeNull()
    expect(useSession.getState().locked).toBe(false)
  })

  it('asks for the code of the authenticator app, keeps the password and does not count it as a wrong try', async () => {
    loginMock.mockRejectedValueOnce({ response: { data: { message: 'Enter the code', errorCode: 'MFA_REQUIRED' } } }).mockResolvedValue({ userId: 'u1', accessToken: 'new' })
    render(<LockScreen />); type('pw'); press()
    fireEvent.change(await screen.findByLabelText('Code from your authenticator app'), { target: { value: ' 123456 ' } })
    expect((screen.getByLabelText('Password') as HTMLInputElement).value).toBe('pw')
    press()
    await waitFor(() => expect(useSession.getState().locked).toBe(false))
    expect(loginMock.mock.calls[1][3]).toBe('123456')
  })
})
