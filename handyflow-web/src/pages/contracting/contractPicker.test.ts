import { describe, expect, it } from 'vitest'
import { pickable, wantsNextPage } from './contractPicker'

const c = (id: string, status = 'SIGNED', title = 'Cleaning') => ({ id, contractNumber: 'CTR-' + id, title, status })

describe('contract picker', () => {
  it('leaves out ended contracts and filters by number or title', () => {
    const all = [c('1'), c('2', 'TERMINATED'), c('3', 'DRAFT', 'Security services')]
    expect(pickable(all, '').map(x => x.id)).toEqual(['1', '3'])
    expect(pickable(all, 'secur').map(x => x.id)).toEqual(['3'])
    expect(pickable(all, 'ctr-1').map(x => x.id)).toEqual(['1'])
    expect(pickable(all, 'nothing')).toEqual([])
  })
  it('asks for more pages only while the server says there are more, up to the cap', () => {
    expect(wantsNextPage({ last: false }, 1)).toBe(true)
    expect(wantsNextPage({ last: true }, 1)).toBe(false)
    expect(wantsNextPage(undefined, 1)).toBe(false)
    expect(wantsNextPage({ last: false }, 10)).toBe(false)
  })
})
