import { describe, expect, it } from 'vitest'
import { nextPage, readPage } from './projectPaging'

describe('project paging', () => {
  it('reads a Spring page inside the envelope', () => {
    const p = readPage<number>({ data: { data: { content: [1, 2], number: 0, last: false, totalElements: 250 } } })
    expect(p.items).toEqual([1, 2]); expect(p.total).toBe(250); expect(nextPage(p)).toBe(1)
  })
  it('stops on the last page', () => {
    expect(nextPage(readPage({ data: { data: { content: [1], number: 2, last: true, totalElements: 201 } } }))).toBeUndefined()
  })
  it('accepts a plain array as one complete page', () => {
    const p = readPage<number>({ data: { data: [1, 2, 3] } })
    expect(p.items.length).toBe(3); expect(nextPage(p)).toBeUndefined()
  })
  it('copes with an empty reply', () => { expect(readPage({}).items).toEqual([]) })
})
