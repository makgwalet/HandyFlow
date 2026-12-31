// Fails when a web call goes to an address the server does not have.
//
//   node scripts/check-api-calls.mjs --api ../openapi.json            the description made by tools/api/ApiDescription.java
//   add --list to print every call and what it goes to
//
// Calls that are only known at run time, and calls to addresses that are still to be built, stand in api-calls.reviewed.json with a reason. Each entry has a last day; after it the
// check fails again. An entry that is no longer needed fails too, so the list cannot grow old.
import { readFileSync } from "node:fs"
import { dirname, join, resolve } from "node:path"
import { fileURLToPath } from "node:url"
import { findCalls } from "./api-calls.mjs"

const UUID = /^[0-9a-f]{8}-([0-9a-f]{4}-){3}[0-9a-f]{12}$/i

/** The addresses of the server, ready to compare with. */
export function server(description) {
  const by = new Map()
  for (const [path, ops] of Object.entries(description.paths)) {
    const kinds = {}
    for (const o of Object.values(ops)) for (const p of o.parameters ?? []) if (p.in === "path") kinds[p.name] = p.schema?.format === "uuid" ? "uuid" : p.schema?.type === "integer" ? "integer" : p.schema?.$ref ? choices(description, p.schema.$ref) : "text"
    const parts = path.slice(1).split("/").map(s => { const m = /^\{(\*?)(\w+)\}$/.exec(s); return m ? { any: true, rest: m[1] === "*", kind: kinds[m[2]] ?? "text" } : s.includes("{") ? { any: true, kind: "text" } : s === "**" ? { any: true, rest: true, kind: "text" } : { text: s } })
    const n = parts.some(p => p.rest) ? "rest" : parts.length
    if (!by.has(n)) by.set(n, [])
    by.get(n).push({ path, verbs: Object.keys(ops), parts })
  }
  return by
}
const choices = (d, ref) => { const e = d.components.schemas[ref.split("/").pop()]?.enum; return e ? new Set(e) : "text" }

/** One part of an address in the web against one part on the server. {} is only known at run time. */
function fits(part, s, last) {
  if (s.any) {
    if (part.includes("{}")) return true
    if (s.kind === "uuid") return UUID.test(part)
    if (s.kind === "integer") return /^\d+$/.test(part)
    return s.kind instanceof Set ? s.kind.has(part) || s.kind.has(part.toUpperCase()) : true
  }
  if (!part.includes("{}")) return part === s.text
  if (part === "{}") return true
  const re = part.split("{}").map(x => x.replace(/[.*+?^${}()|[\]\\]/g, "\\$&")).join(".*")
  return new RegExp(`^${re}$`).test(s.text) || (last && part.endsWith("{}") && part.slice(0, -2) === s.text)   // "/list{}": the {} is a question mark and what follows
}

/** The server's addresses that a call can go to. */
export function goesTo(call, by, start = false) {
  const parts = call.address.slice(1).split("/"), out = []
  const whole = (e, n) => parts.slice(0, n).every((p, i) => fits(p, e.parts[i], i === parts.length - 1))
  if (start) { for (const list of by.values()) for (const e of list) if (e.parts.length > parts.length && whole(e, parts.length)) return [e]; return [] }
  for (const e of by.get(parts.length) ?? []) if (whole(e, parts.length)) out.push(e)
  // the last {} may itself hold more than one part, or none
  if (out.length === 0 && parts.at(-1) === "{}") { for (const e of by.get(parts.length - 1) ?? []) if (whole(e, parts.length - 1)) out.push(e) }
  // "/price-book{}": the {} is what a helper adds, which can be nothing or more parts
  if (/[^/]\{\}$/.test(parts.at(-1))) {
    const cut = parts.at(-1).slice(0, -2)
    for (const list of by.values()) for (const e of list) if (e.parts.length > parts.length && whole(e, parts.length - 1) && fits(cut, e.parts[parts.length - 1], false)) out.push(e)
  }
  for (const e of by.get("rest") ?? []) { const n = e.parts.findIndex(p => p.rest); if (parts.length > n && whole(e, n)) out.push(e) }
  return out
}

/** What is wrong with each call: null when nothing is. */
export function judge(call, by) {
  if (call.verbs) return call.verbs.some(verb => judge({ ...call, verb, verbs: undefined }, by) === null) ? null : judge({ ...call, verbs: undefined }, by)   // chosen together with the address
  if (call.or?.some(address => judge({ ...call, address, or: undefined }, by) === null)) return null
  if (call.address === null) return "The address is only known at run time"
  const all = goesTo(call, by)
  if (all.some(e => call.verb === "any" || e.verbs.includes(call.verb))) return null
  if (all.length > 0) return `The server has ${all[0].path} for ${all[0].verbs.map(v => v.toUpperCase()).join(", ")} only`
  if (call.start && goesTo(call, by, true).length > 0) return null
  return "The server has no such address"
}

export function check(calls, description, reviewed, today) {
  const by = server(description), problems = [], used = new Set()
  for (const c of calls) {
    const why = judge(c, by)
    if (!why) continue
    const e = reviewed.find(r => r.file === c.file && (r.call === (c.address ?? c.text)) && (!r.verb || r.verb === c.verb))
    if (e) { used.add(e); if (!e.until || e.until >= today) continue }
    problems.push({ ...c, why: e ? `${why}, and its place on the reviewed list ended on ${e.until}` : why })
  }
  return { problems, unused: reviewed.filter(r => !used.has(r)) }
}

if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  const here = dirname(fileURLToPath(import.meta.url)), arg = n => { const i = process.argv.indexOf(n); return i < 0 ? null : process.argv[i + 1] }
  if (!arg("--api")) { console.error("Give the API description: --api <openapi.json>. Make it with: java tools/api/ApiDescription.java platform/src/main/java openapi.json"); process.exit(2) }
  const description = JSON.parse(readFileSync(arg("--api"), "utf8")), all = JSON.parse(readFileSync(join(here, "api-calls.reviewed.json"), "utf8")), today = new Date().toISOString().slice(0, 10)
  const apps = { "handyflow-web": join(here, "../src"), "handyflow-admin": join(here, "../../handyflow-admin/src"), "handyflow-guard": join(here, "../../HandyFlow-Apps/handyflow-guard/src"), "handyflow-fuel": join(here, "../../HandyFlow-Apps/handyflow-fuel") }
  let bad = 0
  for (const [app, root] of Object.entries(apps)) {
    const calls = findCalls(root), { problems, unused } = check(calls, description, all[app] ?? [], today)
    if (process.argv.includes("--list")) for (const c of calls) console.log(`${app}/${c.file}:${c.line} ${c.verb} ${c.address ?? "? " + c.text}`)
    for (const p of problems) console.error(`${app}/${p.file}:${p.line}  ${p.verb.toUpperCase()} ${p.address ?? p.text}\n    ${p.why}`)
    for (const u of unused) console.error(`${app}/${u.file}  ${u.call}\n    is on the reviewed list and not needed any more: take it off`)
    bad += problems.length + unused.length
    console.log(`${app}: ${calls.length} calls, ${problems.length} without a server address, ${(all[app] ?? []).length} reviewed`)
  }
  process.exit(bad ? 1 : 0)
}
