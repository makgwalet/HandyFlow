import { beforeEach, describe, expect, it, vi } from 'vitest'
import { fetchPart, PartNotLoaded, reloadPage } from './fetchPart'

const gone = () => Promise.reject(new TypeError('Failed to fetch dynamically imported module'))

describe('fetching a part of the app', () => {
  beforeEach(() => { sessionStorage.clear(); reloadPage.now = vi.fn() })

  it('tries again after a short dropout', async () => {
    const load = vi.fn().mockRejectedValueOnce(new Error('x')).mockResolvedValue({ Page: 1 })
    expect(await fetchPart(load)).toEqual({ Page: 1 })
    expect(reloadPage.now).not.toHaveBeenCalled()
  })

  it('loads the new release once when the old part is gone, and does not go round in circles', async () => {
    void fetchPart(gone)
    await vi.waitFor(() => expect(reloadPage.now).toHaveBeenCalledTimes(1), 2000)
    await expect(fetchPart(gone)).rejects.toBeInstanceOf(PartNotLoaded)
    expect(reloadPage.now).toHaveBeenCalledTimes(1)
  })

  it('does not reload without a connection', async () => {
    const offline = vi.spyOn(navigator, 'onLine', 'get').mockReturnValue(false)
    await expect(fetchPart(gone)).rejects.toMatchObject({ offline: true })
    expect(reloadPage.now).not.toHaveBeenCalled()
    offline.mockRestore()
  })
})
