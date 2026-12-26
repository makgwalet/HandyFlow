#!/usr/bin/env node
/*
 * What a browser downloads for the sign-in page and for each module, compressed (gzip -9), JavaScript and CSS together. Fonts and pictures are left out.
 *
 *   node scripts/bundle-size.mjs                 table of dist/
 *   node scripts/bundle-size.mjs --check         the same, and fails when a budget is broken (CI runs this)
 *   node scripts/bundle-size.mjs --dist <dir>    another build, for a comparison; build it with --manifest
 *   node scripts/bundle-size.mjs --json          the numbers only
 *
 * How it counts, from Vite's manifest: everything a browser with an empty cache downloads to open the address.
 *   sign-in   the entry, what it needs before it runs, and the sign-in page
 *   module    the entry, the shell with the menu, the page, and the largest single part that the page may fetch next (a section, a map, a chart). So a module
 *             is judged by its worst section, not by its smallest.
 * A page that has no part of its own is inside the entry. That is how the whole app was before pages were split: every address cost the same.
 */
import { gzipSync } from 'node:zlib'
import { existsSync, readFileSync } from 'node:fs'
import { dirname, join, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'

export const BUDGET_KB = { signIn: 200, module: 400 }

const args = process.argv.slice(2)
const root = resolve(dirname(fileURLToPath(import.meta.url)), '..')
const dist = args.includes('--dist') ? resolve(args[args.indexOf('--dist') + 1]) : join(root, 'dist')
const manifestFile = join(dist, '.vite/manifest.json')
if (!existsSync(manifestFile)) { console.error(`No ${manifestFile}. Build first: npx vite build`); process.exit(2) }
const manifest = JSON.parse(readFileSync(manifestFile, 'utf8'))

const sizes = new Map()
const size = file => { if (!sizes.has(file)) sizes.set(file, gzipSync(readFileSync(join(dist, file)), { level: 9 }).length); return sizes.get(file) }
const kb = files => [...files].reduce((sum, f) => sum + size(f), 0) / 1024

/** Every file that a part needs before it can run. */
function needs(key, files = new Set(), seen = new Set()) {
  const chunk = manifest[key]
  if (!chunk || seen.has(key)) return files
  seen.add(key)
  files.add(chunk.file)
  for (const css of chunk.css ?? []) files.add(css)
  for (const next of chunk.imports ?? []) needs(next, files, seen)
  return files
}

/** The parts that these parts may fetch later, themselves included in what they need. */
function mayFetch(key, seen = new Set()) {
  const chunk = manifest[key]
  if (!chunk || seen.has(key)) return []
  seen.add(key)
  return [...(chunk.dynamicImports ?? []), ...(chunk.imports ?? []).filter(k => !manifest[k]?.isEntry).flatMap(k => mayFetch(k, seen))]
}

const join2 = (...sets) => new Set(sets.flatMap(s => [...s]))
const without = (a, b) => new Set([...a].filter(f => !b.has(f)))
const partOf = path => [`src/${path}.tsx`, `src/${path}.ts`].find(k => manifest[k]) ?? null

const entry = needs('index.html')
const signIn = join2(entry, needs(partOf('pages/auth/LoginPage')))
const shell = needs(partOf('components/shell/AppShell'))

// Which file shows which address, from the route table.
const app = readFileSync(join(root, 'src/App.tsx'), 'utf8')
const fileOf = new Map([...app.matchAll(/const (\w+) = lazyPage\(\(\) => import\('\.\/([^']+)'\)/g)].map(m => [m[1], m[2]]))
const inShell = app.slice(app.indexOf('<AppShell />'))
const pages = new Map()
for (const [text, isInShell] of [[app.slice(0, app.indexOf('<AppShell />')), false], [inShell, true]]) {
  for (const m of text.matchAll(/<Route\s+path="([^"]+)"\s+element=\{(.*?)\}\s*\/>/g)) {
    const name = [...m[2].matchAll(/<(\w+)/g)].map(x => x[1]).findLast(n => fileOf.has(n))
    if (name && !pages.has(fileOf.get(name))) pages.set(fileOf.get(name), { address: m[1], isInShell })
  }
}
pages.set('pages/billing/pages', { address: '/billing', isInShell: true })

const rows = [...pages].map(([file, { address, isInShell }]) => {
  const key = partOf(file)
  const page = join2(entry, isInShell ? shell : [], needs(key))
  let largest = { files: new Set(), name: '' }
  for (const next of new Set(key ? mayFetch(key) : [])) {
    const files = without(needs(next), page)
    if (kb(files) > kb(largest.files)) largest = { files, name: next.replace(/^src\/pages\//, '').replace(/\.tsx?$/, '') }
  }
  return { address, module: Math.round((kb(page) + kb(largest.files)) * 10) / 10, page: Math.round(kb(page) * 10) / 10, largest: largest.name, largestKb: Math.round(kb(largest.files) * 10) / 10 }
}).sort((a, b) => b.module - a.module)

const result = { signInKb: Math.round(kb(signIn) * 10) / 10, rows }
if (args.includes('--json')) { console.log(JSON.stringify(result, null, 2)); process.exit(0) }

console.log(`Sign-in page: ${result.signInKb} KB compressed (budget ${BUDGET_KB.signIn})\n`)
console.log('Module page                                         total KB   page   largest part')
for (const r of rows.slice(0, args.includes('--all') || args.includes('--check') ? undefined : 40))
  console.log(`${r.address.slice(0, 50).padEnd(50)} ${String(r.module).padStart(9)} ${String(r.page).padStart(6)}   ${r.largest ? `${r.largestKb}  ${r.largest}` : ''}`)

if (args.includes('--check')) {
  const over = [...(result.signInKb > BUDGET_KB.signIn ? [`sign-in is ${result.signInKb} KB, the budget is ${BUDGET_KB.signIn}`] : []),
    ...rows.filter(r => r.module > BUDGET_KB.module).map(r => `${r.address} is ${r.module} KB, the budget is ${BUDGET_KB.module}`)]
  if (over.length) { console.error(`\nOver budget:\n  ${over.join('\n  ')}\nFetch a heavy part when it is opened: lazyPage in src/lib/lazyPage.ts.`); process.exit(1) }
  console.log('\nWithin budget.')
}
