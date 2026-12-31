// Writes TypeScript types from the API description, for the parts listed below. Tests use them for the answers they make up (src/test/serverReplies.ts), so an answer the server would
// never give does not compile.
//
//   node scripts/api-types.mjs --api ../openapi.json            write src/api/generated/<part>.ts
//   node scripts/api-types.mjs --api ../openapi.json --check    fail when a file is not up to date
import { existsSync, mkdirSync, readFileSync, writeFileSync } from "node:fs"
import { dirname, join, resolve } from "node:path"
import { fileURLToPath } from "node:url"

/** Part -> the addresses it covers. Add a part here when its tests move to typed answers. */
export const PARTS = { fuel: "/api/v1/fuel/", marketing: "/api/v1/marketing/" }

export function typesOf(description, prefix) {
  const S = description.components.schemas, names = new Map(), taken = new Set(), queue = []
  const nameOf = key => {
    if (!names.has(key)) {
      const parts = key.split("_")[0].split(".").filter(p => /^[A-Z]/.test(p)), of = key.includes("_") ? key.split("_").slice(1).join("").replace(/[^A-Za-z0-9]/g, "") : ""
      let n = parts.join("") + of, i = 2
      while (taken.has(n)) n = parts.join("") + of + i++
      taken.add(n); names.set(key, n); queue.push(key)
    }
    return names.get(key)
  }
  const type = s => {
    if (!s || Object.keys(s).length === 0) return "unknown"
    if (s.$ref) return nameOf(s.$ref.slice("#/components/schemas/".length))
    if (s.anyOf) return s.anyOf.map(type).join(" | ")
    if (s.enum) return s.enum.map(v => JSON.stringify(v)).join(" | ") || "string"
    if (s.type === "array") { const t = type(s.items); return /[|]/.test(t) ? `(${t})[]` : `${t}[]` }
    if (s.type === "integer" || s.type === "number") return "number"
    if (s.type === "object" && s.additionalProperties !== undefined) return `Record<string, ${type(s.additionalProperties)}>`
    if (s.type === "object") return `{ ${fields(s).join("; ")} }`
    return s.format === "binary" ? "Blob" : s.type
  }
  const fields = s => Object.entries(s.properties ?? {}).map(([k, v]) => `${/^\w+$/.test(k) ? k : JSON.stringify(k)}${(s.required ?? []).includes(k) ? "" : "?"}: ${type(v)}`)
  /** What the web gets: apiClient takes the {success, data} wrapper off. */
  const payload = s => {
    const key = s?.$ref?.slice("#/components/schemas/".length)
    return key?.startsWith("shared.ApiResponse") ? type(S[key].properties.data) : type(s)
  }
  const replies = []
  for (const [path, ops] of Object.entries(description.paths)) {
    if (!`${path}/`.startsWith(prefix)) continue
    for (const [verb, op] of Object.entries(ops)) { const c = op.responses["200"].content; replies.push(`  "${verb.toUpperCase()} ${path}": ${c ? payload(c["application/json"].schema) : "null"}`) }
  }
  const types = []
  while (queue.length) { const key = queue.shift(), s = S[key]; types.push([names.get(key), s.type === "object" && s.additionalProperties === undefined ? `export interface ${names.get(key)} {\n${fields(s).map(f => `  ${f}\n`).join("")}}` : `export type ${names.get(key)} = ${type(s)}`]) }
  types.sort((a, b) => (a[0] < b[0] ? -1 : 1))
  return `// Made by scripts/api-types.mjs from the server's own code. Do not change it by hand.\n\n/** What each address answers, without the {success, data} wrapper. */\nexport interface Replies {\n${replies.join("\n")}\n}\n\n${types.map(t => t[1]).join("\n\n")}\n`
}

if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  const i = process.argv.indexOf("--api"), here = dirname(fileURLToPath(import.meta.url)), folder = join(here, "../src/api/generated")
  if (i < 0) { console.error("Give the API description: --api <openapi.json>"); process.exit(2) }
  const description = JSON.parse(readFileSync(process.argv[i + 1], "utf8"))
  let old = 0
  mkdirSync(folder, { recursive: true })
  for (const [part, prefix] of Object.entries(PARTS)) {
    const file = join(folder, `${part}.ts`), text = typesOf(description, prefix)
    if (!process.argv.includes("--check")) { writeFileSync(file, text); console.log(`${part}: written`) }
    else if (!existsSync(file) || readFileSync(file, "utf8").replaceAll("\r\n", "\n") !== text) { old++; console.error(`src/api/generated/${part}.ts is not what the server has now. Run: node scripts/api-types.mjs --api <openapi.json>`) }
  }
  process.exit(old ? 1 : 0)
}
