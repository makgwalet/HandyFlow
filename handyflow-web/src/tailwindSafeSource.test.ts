import { describe, it, expect } from 'vitest'
import { readdirSync, readFileSync } from 'node:fs'
import { join } from 'node:path'

/**
 * Tailwind reads every source file, comments included, and turns anything shaped like [name:value] into CSS. When "name" cannot start a CSS
 * property (a time zone such as minus two and SAST), the CSS is invalid and the production build stops (C10).
 */
const BAD = new RegExp('\\[' + '-?\\d[\\w.-]*:[^\\]\\s]+\\]')

function files(dir: string): string[] {
  return readdirSync(dir, { withFileTypes: true }).flatMap(e => e.isDirectory() ? files(join(dir, e.name)) : /\.(ts|tsx|css|html)$/.test(e.name) ? [join(dir, e.name)] : [])
}

describe('source text Tailwind would turn into broken CSS', () => {
  it('recognises the shape that broke the build', () => { expect(BAD.test('[' + '-2:SAST]')).toBe(true) })
  it('is nowhere in src', () => { expect(files('src').filter(f => BAD.test(readFileSync(f, 'utf8')))).toEqual([]) })
})
