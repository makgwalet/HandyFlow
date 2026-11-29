// @vitest-environment node
import { describe, expect, it } from "vitest"
import { readdirSync, readFileSync } from "node:fs"
import { join } from "node:path"

/**
 * `new Date().toISOString()` is the date in UTC. Between midnight and 02:00 in South Africa that is still yesterday, so
 * a default date or a "not after today" limit built from it is a day behind (audit section 6, item 9). Accounting
 * pages take today from `todayLocal()`.
 */
describe("accounting pages and today's date", () => {
  const dir = __dirname
  const sources = readdirSync(dir).filter(f => /\.(ts|tsx)$/.test(f) && !/\.test\.(ts|tsx)$/.test(f))

  it("find the pages to check", () => { expect(sources.length).toBeGreaterThan(20) })

  it.each(sources)("%s does not take today's date from UTC", file => {
    expect(readFileSync(join(dir, file), "utf8")).not.toMatch(/toISOString\(\)/)
  })
})
