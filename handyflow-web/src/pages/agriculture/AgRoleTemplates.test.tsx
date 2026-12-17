import { describe, it, expect, vi } from "vitest"
import { render, screen } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import AgRoleTemplates from "./AgRoleTemplates"

vi.mock("../../api/client", () => ({
  apiClient: { get: vi.fn().mockResolvedValue({ data: [
    { key: "FIELD_WORKER", name: "Field worker", description: "Records from the field.", permissions: ["AGRICULTURE_READ", "AGRICULTURE_CAPTURE"] },
  ] }) },
}))

describe("role starting points", () => {
  it("lists each template with its permissions, sorted", async () => {
    render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><AgRoleTemplates /></QueryClientProvider>)
    expect(await screen.findByText("Field worker", { selector: "div" })).toBeTruthy()
    expect(screen.getByText("AGRICULTURE_CAPTURE, AGRICULTURE_READ")).toBeTruthy()
  })
})
