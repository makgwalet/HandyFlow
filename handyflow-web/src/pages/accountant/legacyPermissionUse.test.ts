import { describe, expect, it } from "vitest"
import { readdirSync, readFileSync } from "node:fs"
import { join } from "node:path"

// ACCOUNTANT_WRITE and ACCOUNTANT_READ are being retired from roles (docs/accountant/retire-legacy-permissions.sql).
// A screen that checks only the old permission would disappear for everyone once that is done.
const dir = __dirname
const files = readdirSync(dir).filter(f => /\.(ts|tsx)$/.test(f) && !/\.test\./.test(f))

describe("legacy accountant permissions", () => {
  it("is never the only permission a screen checks", () => {
    let seen = 0
    for (const f of files) {
      const src = readFileSync(join(dir, f), "utf8")
      if (!/usePermission\("ACCOUNTANT_(WRITE|READ)"\)/.test(src)) continue
      seen++
      const others = [...src.matchAll(/usePermission\("(ACCOUNTANT_[A-Z_]+)"\)/g)].map(m => m[1]).filter(n => n !== "ACCOUNTANT_WRITE" && n !== "ACCOUNTANT_READ")
      expect(others.length, `${f} checks only the old permission`).toBeGreaterThan(0)
    }
    expect(seen).toBeGreaterThan(3)
  })
})
