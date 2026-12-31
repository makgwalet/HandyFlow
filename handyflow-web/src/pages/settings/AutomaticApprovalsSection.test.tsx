// @vitest-environment jsdom
import { afterEach, expect, it, vi } from "vitest"
import { cleanup, render, screen } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import AutomaticApprovalsSection from "./AutomaticApprovalsSection"

const get = vi.hoisted(() => vi.fn())
vi.mock("../../api/client", () => ({ apiClient: { get } }))
afterEach(cleanup)

const row = (module: string, label: string, always: boolean) => ({ module, entityType: label, label, always })
const show = (rows: object[], modules: string[]) => {
  get.mockImplementation(async (url: string) => ({ data: url.endsWith("/automatic") ? rows : modules.map(moduleKey => ({ moduleKey, accessible: true })) }))
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><AutomaticApprovalsSection /></QueryClientProvider>)
}

it("lists the documents of the company's own applications, without a rule and with a rule for some", async () => {
  show([row("fuel", "Fuel prices", true), row("ap", "Supplier bills", false), row("supplychain", "Purchase requisitions", true)], ["fuel", "ap"])
  expect(await screen.findByText("Fuel prices")).toBeTruthy()
  expect(screen.getByText("Supplier bills")).toBeTruthy()
  expect(screen.getByText(/No rule says who must approve these/)).toBeTruthy()
  expect(screen.getByText(/for example above an amount/)).toBeTruthy()
  expect(screen.queryByText("Purchase requisitions")).toBeNull()
})
it("says when everything has a rule", async () => {
  show([], ["fuel"])
  expect(await screen.findByText("Every kind of document has an approval rule.")).toBeTruthy()
})
