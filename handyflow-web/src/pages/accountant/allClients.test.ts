import { describe, expect, it } from "vitest"
import { collectPages } from "./allClients"

describe("collectPages", () => {
  it("keeps going until the last page", async () => {
    const pages = [{ content: [1, 2], last: false }, { content: [3], last: true }]
    expect(await collectPages(async n => pages[n])).toEqual([1, 2, 3])
  })
  it("stops on an empty page", async () => {
    expect(await collectPages(async () => ({ content: [], last: false }))).toEqual([])
  })
  it("accepts a plain array", async () => {
    expect(await collectPages(async () => [7, 8])).toEqual([7, 8])
  })
  it("stops at the page limit", async () => {
    let calls = 0
    await collectPages(async () => { calls++; return { content: [1], last: false } }, 3)
    expect(calls).toBe(3)
  })
})
