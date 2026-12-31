// Made-up answers of the server for a test, held to what the server really has.
//
//   const server = fakeServer<Replies>()                                     Replies from src/api/generated/<part>.ts
//   vi.mock("../../api/client", () => ({ apiClient: server.client }))        make the server in vi.hoisted when the import is above it
//   server.on("GET /api/v1/fuel/dashboard-summary", { today: "2026-12-31", ... })
//
// An address the server does not have, or a field that is missing or wrong, does not compile. A call that nobody made an answer for fails with its address, so it cannot pass unseen.
import { vi } from "vitest"

type Answer<T> = T | Error | (() => T | Error)
type Verb = "GET" | "POST" | "PUT" | "PATCH" | "DELETE"

const pattern = (address: string) => new RegExp(`^${address.split(/\{\w+\}/).map(p => p.replace(/[.*+?^$()|[\]\\]/g, "\\$&")).join("[^/]+")}$`)

export function fakeServer<R extends object>() {
  let answers: { verb: string; is: RegExp; plain: boolean; answer: unknown }[] = []
  const call = (verb: Verb) => vi.fn(async (url: string) => {
    const path = url.split("?")[0], fit = answers.filter(a => a.verb === verb && a.is.test(path)), found = fit.find(a => a.plain) ?? fit[0]
    if (!found) throw new Error(`No answer was made for ${verb} ${path}`)
    const answer = typeof found.answer === "function" ? (found.answer as () => unknown)() : found.answer
    if (answer instanceof Error) throw answer
    return { data: answer }   // the real client has taken the {success, data} wrapper off
  })
  const client = { get: call("GET"), post: call("POST"), put: call("PUT"), patch: call("PATCH"), delete: call("DELETE") }
  return {
    client,
    on<K extends keyof R & string>(address: K, answer: Answer<R[K]>) {
      const [verb, path] = address.split(" ")
      answers = [{ verb, is: pattern(path), plain: !path.includes("{"), answer }, ...answers]
    },
    reset() { answers = []; for (const f of Object.values(client)) f.mockClear() },
  }
}

/** The answer to a call the person may not make, or that finds nothing. */
export const refused = (status: number, message?: string) => Object.assign(new Error("refused"), { response: { status, data: { message } } })
