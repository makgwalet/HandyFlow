import { describe, expect, it } from 'vitest'
import { DiskKV, deviceId, type Backend } from './diskkv'

class Fake implements Backend {
  main: string | null = null; bak: string | null = null; aside: string | null = null
  writes = 0; failNext = 0; delayMs = 0
  async read(w: 'main' | 'bak') { return w === 'main' ? this.main : this.bak }
  async write(c: string) {
    if (this.delayMs) await new Promise((r) => setTimeout(r, this.delayMs))
    if (this.failNext > 0) { this.failNext--; throw new Error('disk full') }
    this.bak = this.main ?? this.bak; this.main = c; this.writes++
  }
  async setAside() { this.aside = this.main; this.main = null }
}
const legacy = (data: Record<string, string>) => ({ keys: Object.keys(data), get: (k: string) => data[k] ?? null, remove: (k: string) => { delete data[k] } })

describe('DiskKV', () => {
  it('saves what is set and reads it back after a restart', async () => {
    const b = new Fake(); const a = await DiskKV.open(b)
    a.set('x', '1'); await a.flush()
    const again = await DiskKV.open(b)
    expect(again.get('x')).toBe('1'); expect(again.report.source).toBe('main')
  })

  it('moves the old browser data across, checks it, then removes the old copy, once', async () => {
    const old: Record<string, string> = { 'hf-pos.queue': '[{"id":"s1"}]', 'hf-pos.slip-counter': '7' }
    const b = new Fake(); const a = await DiskKV.open(b, legacy(old))
    expect(a.get('hf-pos.slip-counter')).toBe('7'); expect(a.report.migrated).toBe(2)
    expect(Object.keys(old)).toHaveLength(0)
    expect(JSON.parse(b.main as string)['hf-pos.queue']).toBe('[{"id":"s1"}]')
    const second = await DiskKV.open(b, legacy({ 'hf-pos.slip-counter': '1' })) // a later start does not migrate over real data
    expect(second.get('hf-pos.slip-counter')).toBe('7'); expect(second.report.migrated).toBe(0)
  })

  it('keeps the old copy when the new file cannot be saved', async () => {
    const old: Record<string, string> = { 'hf-pos.queue': '[1]' }
    const b = new Fake(); b.failNext = 99
    await expect(DiskKV.open(b, legacy(old))).rejects.toThrow('disk full') // start-up stops; nothing is lost
    expect(old['hf-pos.queue']).toBe('[1]')
  })

  it('opens from the backup when the main file is broken, sets the broken one aside and does not overwrite the backup with it', async () => {
    const b = new Fake(); b.main = '{ broken'; b.bak = '{"q":"good"}'
    const a = await DiskKV.open(b)
    expect(a.get('q')).toBe('good'); expect(a.report).toMatchObject({ source: 'backup', setAside: true })
    expect(b.aside).toBe('{ broken')
    expect(JSON.parse(b.main as string).q).toBe('good')
  })

  it('refuses contents that are not a plain map of text', async () => {
    const b = new Fake(); b.main = '{"q":5}'; b.bak = null
    const a = await DiskKV.open(b)
    expect(a.report.setAside).toBe(true); expect(a.get('q')).toBeNull()
  })

  it('says so when the disk write fails, stays unsaved, and saves on the next flush once the disk works', async () => {
    const b = new Fake(); const a = await DiskKV.open(b)
    b.failNext = 1; a.set('x', '1')
    await expect(a.flush()).rejects.toThrow('disk full')
    expect(a.unsaved).toBe(true)
    b.failNext = 0
    await a.flush(); expect(a.unsaved).toBe(false); expect(JSON.parse(b.main as string).x).toBe('1')
  })

  it('joins quick changes into few writes and always ends with the last value', async () => {
    const b = new Fake(); b.delayMs = 5; const a = await DiskKV.open(b)
    for (let i = 0; i < 20; i++) a.set('n', String(i))
    await a.flush()
    expect(JSON.parse(b.main as string).n).toBe('19'); expect(b.writes).toBeLessThan(5)
  })

  it('makes a till id once and keeps it', async () => {
    const a = await DiskKV.open(new Fake())
    const id = deviceId(a)
    expect(id).toMatch(/^till-[0-9a-f]{16}$/); expect(deviceId(a)).toBe(id)
  })
})
