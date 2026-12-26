import { describe, it, expect, beforeEach } from 'vitest'
import { AxiosError } from 'axios'
import { apiClient } from './client'
import { useToastStore } from '../store/toast.store'

const refuse = (errorCode: string) => apiClient.post('/x', {}, {
  adapter: async config => { throw new AxiosError('402', 'ERR', config, null, { data: { message: 'Read-only for now', errorCode }, status: 402, statusText: '', headers: {}, config }) },
})

describe('a 402 that is not a lockout', () => {
  beforeEach(() => useToastStore.setState({ toasts: [] }))
  it('says why, once, and stays on the page', async () => {
    const before = window.location.href
    for (const code of ['SUBSCRIPTION_READ_ONLY', 'SUBSCRIPTION_READ_ONLY', 'SUBSCRIPTION_RESTRICTED']) await expect(refuse(code)).rejects.toBeTruthy()
    expect(useToastStore.getState().toasts.map(t => t.message)).toEqual(['Read-only for now'])
    expect(window.location.href).toBe(before)
  })
})
