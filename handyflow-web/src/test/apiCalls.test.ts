// The check that every web call has an address on the server (scripts/check-api-calls.mjs), tried on small made-up screens.
import { afterAll, beforeAll, describe, expect, it } from "vitest"
import { mkdtempSync, rmSync, writeFileSync } from "node:fs"
import { tmpdir } from "node:os"
import { join } from "node:path"
// @ts-expect-error a script without types
import { findCalls } from "../../scripts/api-calls.mjs"
// @ts-expect-error a script without types
import { check, server } from "../../scripts/check-api-calls.mjs"

const uuid = { name: "id", in: "path", schema: { type: "string", format: "uuid" } }
const description = { components: { schemas: {} }, paths: {
  "/api/v1/things": { get: {}, post: {} },
  "/api/v1/things/{id}": { get: { parameters: [uuid] }, put: { parameters: [uuid] } },
  "/api/v1/things/{id}/close": { post: { parameters: [uuid] } },
  "/api/v1/things/{id}/lines": { get: { parameters: [uuid] } },
} }
interface Problem { file: string; line: number; verb: string; address: string | null; why: string }
let folder = ""
beforeAll(() => { folder = mkdtempSync(join(tmpdir(), "calls-")) })
afterAll(() => rmSync(folder, { recursive: true, force: true }))

function look(files: Record<string, string>, reviewed: object[] = [], today = "2026-12-31"): { problems: Problem[]; unused: object[] } {
  const root = mkdtempSync(join(folder, "x-"))
  for (const [name, text] of Object.entries(files)) writeFileSync(join(root, name), text)
  return check(findCalls(root), description, reviewed, today)
}
const wrong = (text: string) => look({ "a.tsx": text }).problems.map(p => `${p.verb} ${p.address}: ${p.why}`)

describe("every web call has an address on the server", () => {
  it("passes good calls, however the address is written", () => {
    expect(look({
      "base.ts": `export const BASE = "/api/v1/things"\nexport const one = (id: string) => \`\${BASE}/\${id}\``,
      "a.tsx": `import { BASE, one } from "./base"
        const U = { list: BASE, lines: (id: string) => \`\${one(id)}/lines\` }
        const send = (path: string) => apiClient.post(\`\${BASE}/\${path}\`)
        function Panel({ base }: { base: string }) { const url = \`\${base}/lines\`; return apiClient.get(url) }
        export function go(id: string, all: boolean) {
          apiClient.get(BASE); apiClient.get(BASE + "?size=10"); apiClient.get(\`\${BASE}\${all ? "?all=1" : ""}\`); apiClient.put(one(id), {}); apiClient.get(U.list); apiClient.get(U.lines(id))
          send(\`\${id}/close\`)
          return <Panel base={one(id)} />
        }`,
    }).problems).toEqual([])
  })

  it("finds a call to an address that is not there", () => {
    expect(wrong(`apiClient.get("/api/v1/things/summary")`)).toEqual(["get /api/v1/things/summary: The server has no such address"])   // "summary" is not an id
    expect(wrong(`apiClient.get(\`/api/v1/things/\${id}/history\`)`)).toHaveLength(1)
    expect(wrong(`const load = (p: string) => apiClient.get("/api/v1/" + p); load("things"); load("thing")`)).toEqual(["get /api/v1/thing: The server has no such address"])
    expect(wrong(`const LINKS = [{ url: "/api/v1/old/report.pdf" }]`)).toHaveLength(1)
  })

  it("finds the right address with the wrong verb", () => {
    expect(wrong(`apiClient.get(\`/api/v1/things/\${id}/close\`)`)).toEqual(["get /api/v1/things/{}/close: The server has /api/v1/things/{id}/close for POST only"])
  })

  it("says where the wrong part was given, not where the helper is", () => {
    const { problems } = look({ "h.ts": `export const send = (p: string) => apiClient.post(\`/api/v1/things/\${p}\`)`, "b.ts": `import { send } from "./h"\n\nsend(\`\${id}/open\`)` })
    expect(problems.map(p => [p.file, p.line])).toEqual([["b.ts", 3]])
  })

  it("does not pass what is only known at run time, unless it is reviewed", () => {
    const text = `apiClient.get(row.link)`
    expect(wrong(text)).toEqual(["get null: The address is only known at run time"])
    expect(look({ "a.tsx": text }, [{ file: "a.tsx", call: "row.link", why: "sent by the server" }]).problems).toEqual([])
  })

  it("a reviewed call ends on its last day, and one that is not needed any more is reported", () => {
    const text = `apiClient.get("/api/v1/later")`, entry = { file: "a.tsx", verb: "get", call: "/api/v1/later", until: "2027-01-31", why: "to be built" }
    expect(look({ "a.tsx": text }, [entry], "2027-01-31").problems).toEqual([])
    expect(look({ "a.tsx": text }, [entry], "2027-02-01").problems[0].why).toMatch(/ended on 2027-01-31/)
    expect(look({ "a.tsx": `apiClient.get("/api/v1/things")` }, [entry]).unused).toEqual([entry])
  })

  it("reads the server's addresses once", () => { expect([...server(description).keys()].sort()).toEqual([3, 4, 5]) })
})
